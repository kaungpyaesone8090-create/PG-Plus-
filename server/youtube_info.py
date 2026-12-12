"""
Public YouTube video information for the Auto Subtitles screen.

What this module does and does not do
-------------------------------------
It reads only information YouTube publishes for embedding and through its
official Data API: title, channel, thumbnail, duration, and whether the video
has captions. It does NOT download video or audio streams, and it does NOT
fetch caption text for videos the user does not own - that is against
YouTube's terms and infringes the rights of whoever made the video.

Captions for a user's OWN videos are available through the Data API's
captions.download endpoint, which requires the owner's OAuth token. That flow
belongs in the app, not here, and is listed as a backend requirement.
"""

from __future__ import annotations

import json
import os
import re
import urllib.error
import urllib.parse
import urllib.request

OEMBED = "https://www.youtube.com/oembed"
DATA_API = "https://www.googleapis.com/youtube/v3/videos"
TIMEOUT = 15

_ID_RE = re.compile(r"^[A-Za-z0-9_-]{11}$")
_PATTERNS = [
    re.compile(r"(?<![\w-])(?:youtube\.com|youtube-nocookie\.com)/watch\?(?:[^&]*&)*v=([A-Za-z0-9_-]{11})"),
    re.compile(r"(?<![\w-])youtu\.be/([A-Za-z0-9_-]{11})"),
    re.compile(r"(?<![\w-])(?:youtube\.com|youtube-nocookie\.com)/(?:shorts|embed|live|v)/([A-Za-z0-9_-]{11})"),
]

# ISO-8601 durations the Data API returns, e.g. PT1H2M3S
_DURATION_RE = re.compile(
    r"^P(?:(?P<days>\d+)D)?T(?:(?P<h>\d+)H)?(?:(?P<m>\d+)M)?(?:(?P<s>\d+)S)?$"
)


class YouTubeError(RuntimeError):
    pass


def video_id(value: str) -> str | None:
    text = (value or "").strip()
    if not text:
        return None
    if _ID_RE.match(text):
        return text
    cleaned = text
    for prefix in ("http://", "https://", "www.", "m."):
        if cleaned.startswith(prefix):
            cleaned = cleaned[len(prefix):]
    for pattern in _PATTERNS:
        match = pattern.search(cleaned)
        if match:
            return match.group(1)
    return None


def iso_duration_to_ms(value: str) -> int | None:
    match = _DURATION_RE.match(value or "")
    if not match:
        return None
    parts = {k: int(v) for k, v in match.groupdict(default="0").items()}
    seconds = (
        parts["days"] * 86400 + parts["h"] * 3600 + parts["m"] * 60 + parts["s"]
    )
    return seconds * 1000


def _get_json(url: str) -> dict:
    req = urllib.request.Request(url, headers={"User-Agent": "PGRecapServer"})
    try:
        with urllib.request.urlopen(req, timeout=TIMEOUT) as resp:
            return json.loads(resp.read())
    except urllib.error.HTTPError as e:
        if e.code in (401, 403):
            raise YouTubeError("YouTube refused the request. Check YOUTUBE_API_KEY.")
        if e.code == 404:
            raise YouTubeError("That video is not available - it may be private, removed or region blocked.")
        raise YouTubeError(f"YouTube returned HTTP {e.code}.")
    except urllib.error.URLError as e:
        raise YouTubeError(f"Could not reach YouTube: {e.reason}")
    except json.JSONDecodeError:
        raise YouTubeError("YouTube sent a response this server could not read.")


def lookup(url_or_id: str) -> dict:
    """
    Returns what is publicly known about the video.

    `captionsAvailable` only says whether YouTube reports captions on the video.
    Downloading them still needs the owner's permission, which `captionsNote`
    spells out for the app to show the user.
    """
    vid = video_id(url_or_id)
    if not vid:
        raise YouTubeError("That does not look like a YouTube video link.")

    info: dict = {
        "videoId": vid,
        "watchUrl": f"https://www.youtube.com/watch?v={vid}",
        "title": None,
        "author": None,
        "thumbnailUrl": f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg",
        "durationMs": None,
        "language": None,
        "captionsAvailable": None,
        "source": [],
    }

    # 1. oEmbed: public, no key, gives title / channel / thumbnail.
    oembed_error: str | None = None
    try:
        params = urllib.parse.urlencode({"url": info["watchUrl"], "format": "json"})
        data = _get_json(f"{OEMBED}?{params}")
        info["title"] = data.get("title")
        info["author"] = data.get("author_name")
        info["thumbnailUrl"] = data.get("thumbnail_url") or info["thumbnailUrl"]
        info["source"].append("oembed")
        oembed_error = None
    except YouTubeError as e:
        oembed_error = str(e)

    # 2. Data API (optional): adds duration, caption flag and audio language.
    api_key = os.environ.get("YOUTUBE_API_KEY", "")
    if api_key:
        params = urllib.parse.urlencode({
            "part": "contentDetails,snippet",
            "id": vid,
            "key": api_key,
        })
        data = _get_json(f"{DATA_API}?{params}")
        items = data.get("items") or []
        if not items:
            raise YouTubeError("That video is not available - it may be private, removed or region blocked.")
        item = items[0]
        details = item.get("contentDetails", {})
        snippet = item.get("snippet", {})
        info["durationMs"] = iso_duration_to_ms(details.get("duration", ""))
        info["captionsAvailable"] = str(details.get("caption", "")).lower() == "true"
        info["language"] = snippet.get("defaultAudioLanguage") or snippet.get("defaultLanguage")
        info["title"] = snippet.get("title") or info["title"]
        info["author"] = snippet.get("channelTitle") or info["author"]
        info["source"].append("data-api")
    else:
        info["note"] = (
            "YOUTUBE_API_KEY is not set, so duration, language and the caption flag are unknown."
        )

    if not info["title"]:
        # Report what actually failed instead of guessing at the cause.
        if oembed_error:
            if "reach" in oembed_error.lower():
                raise YouTubeError(f"{oembed_error} Check this server's internet connection.")
            raise YouTubeError(oembed_error)
        raise YouTubeError("Could not read this video's details. It may be private or removed.")

    info["captionsNote"] = (
        "Captions can only be downloaded from videos you own, signed in as that "
        "channel. For any other video, upload a file you are allowed to use and "
        "let speech-to-text write the subtitles."
    )
    return info
