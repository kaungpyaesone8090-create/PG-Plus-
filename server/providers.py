"""
AI providers for the PG Recap server.

Two providers:
  * AzureProvider — real translation, transcription and Burmese text-to-speech.
  * DemoProvider  — no credentials needed. It never pretends to translate or
                    speak: translated text is clearly marked as a demo echo and
                    the audio it returns is a placeholder tone, not speech.

Only the Python standard library and ffmpeg are used.
"""

from __future__ import annotations

import json
import mimetypes
import os
import re
import subprocess
import urllib.error
import urllib.request
import uuid
from pathlib import Path


class ProviderError(RuntimeError):
    """Raised when an upstream AI service or ffmpeg fails."""


# The two Burmese neural voices Azure offers today: one male, one female.
# The app alternates between them for dialogue.
BURMESE_VOICES = [
    {
        "id": "my-MM-ThihaNeural",
        "name": "Thiha - male narrator",
        "gender": "male",
        "language": "my",
        "style": "Steady, storytelling",
    },
    {
        "id": "my-MM-NilarNeural",
        "name": "Nilar - female narrator",
        "gender": "female",
        "language": "my",
        "style": "Clear, calm",
    },
]

MALE_VOICE = BURMESE_VOICES[0]["id"]
FEMALE_VOICE = BURMESE_VOICES[1]["id"]


# --------------------------------------------------------------------------- #
# helpers
# --------------------------------------------------------------------------- #

def run(cmd: list[str]) -> None:
    """Run a command, raising ProviderError with stderr on failure."""
    proc = subprocess.run(cmd, capture_output=True)
    if proc.returncode != 0:
        tail = proc.stderr.decode("utf-8", "replace").strip().splitlines()
        raise ProviderError(f"{cmd[0]} failed: {' | '.join(tail[-3:]) or 'unknown error'}")


def media_duration_ms(path: Path) -> int:
    proc = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration",
         "-of", "default=nw=1:nk=1", str(path)],
        capture_output=True,
    )
    if proc.returncode != 0:
        raise ProviderError("ffprobe could not read the media file")
    try:
        return int(float(proc.stdout.decode().strip()) * 1000)
    except ValueError:
        raise ProviderError("ffprobe returned no duration")


def extract_audio(video: Path, out_mp3: Path) -> None:
    """Mono 16 kHz MP3 — small enough to send, accurate enough to transcribe."""
    run(["ffmpeg", "-y", "-v", "error", "-i", str(video), "-vn",
         "-ac", "1", "-ar", "16000", "-c:a", "libmp3lame", "-b:a", "64k",
         str(out_mp3)])


def srt_time(ms: int) -> str:
    ms = max(0, int(ms))
    h, ms = divmod(ms, 3_600_000)
    m, ms = divmod(ms, 60_000)
    s, ms = divmod(ms, 1000)
    return f"{h:02d}:{m:02d}:{s:02d},{ms:03d}"


def cues_to_srt(cues: list[dict]) -> str:
    out = []
    for i, cue in enumerate(sorted(cues, key=lambda c: c["startMs"]), start=1):
        out.append(str(i))
        out.append(f"{srt_time(cue['startMs'])} --> {srt_time(cue['endMs'])}")
        out.append(cue["text"].strip())
        out.append("")
    return "\n".join(out)


def multipart_body(fields: dict[str, str], files: dict[str, Path]) -> tuple[bytes, str]:
    boundary = f"----pgrecap{uuid.uuid4().hex}"
    parts: list[bytes] = []
    for name, value in fields.items():
        parts.append(
            f"--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"\r\n\r\n"
            f"{value}\r\n".encode("utf-8")
        )
    for name, path in files.items():
        ctype = mimetypes.guess_type(path.name)[0] or "application/octet-stream"
        parts.append(
            f"--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"; "
            f"filename=\"{path.name}\"\r\nContent-Type: {ctype}\r\n\r\n".encode("utf-8")
        )
        parts.append(path.read_bytes())
        parts.append(b"\r\n")
    parts.append(f"--{boundary}--\r\n".encode("utf-8"))
    return b"".join(parts), f"multipart/form-data; boundary={boundary}"


def http_post(url: str, body: bytes, headers: dict[str, str], timeout: int = 300) -> bytes:
    req = urllib.request.Request(url, data=body, headers=headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return resp.read()
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")[:400]
        raise ProviderError(f"{url.split('?')[0]} returned HTTP {e.code}: {detail}")
    except urllib.error.URLError as e:
        raise ProviderError(f"Could not reach {url.split('?')[0]}: {e.reason}")


# --------------------------------------------------------------------------- #
# Azure
# --------------------------------------------------------------------------- #

class AzureProvider:
    """
    Needs three environment variables:
        AZURE_SPEECH_KEY         Speech resource key
        AZURE_SPEECH_REGION      e.g. southeastasia
        AZURE_TRANSLATOR_KEY     Translator resource key
    Optional:
        AZURE_TRANSLATOR_REGION  defaults to AZURE_SPEECH_REGION
        AZURE_SPEECH_ENDPOINT    defaults to https://{region}.api.cognitive.microsoft.com
    """

    name = "azure"

    def __init__(self) -> None:
        self.speech_key = os.environ.get("AZURE_SPEECH_KEY", "")
        self.region = os.environ.get("AZURE_SPEECH_REGION", "")
        self.translator_key = os.environ.get("AZURE_TRANSLATOR_KEY", "")
        self.translator_region = os.environ.get("AZURE_TRANSLATOR_REGION") or self.region
        self.speech_endpoint = (
            os.environ.get("AZURE_SPEECH_ENDPOINT")
            or f"https://{self.region}.api.cognitive.microsoft.com"
        ).rstrip("/")

    @classmethod
    def available(cls) -> bool:
        return bool(os.environ.get("AZURE_SPEECH_KEY") and os.environ.get("AZURE_SPEECH_REGION"))

    def capabilities(self) -> list[str]:
        caps = ["tts", "transcribe", "uploads", "dialogue"]
        if self.translator_key:
            caps.insert(0, "translate")
        return caps

    # ---- translation ---------------------------------------------------- #

    def translate_batch(self, texts: list[str], source: str, target: str, style: str) -> list[str]:
        if not self.translator_key:
            raise ProviderError("AZURE_TRANSLATOR_KEY is not set, so translation is unavailable.")
        out: list[str] = []
        for i in range(0, len(texts), 50):          # Translator takes up to 100 items
            chunk = texts[i:i + 50]
            url = (
                "https://api.cognitive.microsofttranslator.com/translate"
                f"?api-version=3.0&from={source}&to={target}&textType=plain"
            )
            body = json.dumps([{"Text": t} for t in chunk]).encode("utf-8")
            raw = http_post(url, body, {
                "Content-Type": "application/json; charset=utf-8",
                "Ocp-Apim-Subscription-Key": self.translator_key,
                "Ocp-Apim-Subscription-Region": self.translator_region,
            }, timeout=120)
            for item in json.loads(raw):
                out.append(item["translations"][0]["text"])
        return out

    def translate(self, text: str, source: str, target: str, style: str) -> str:
        return self.translate_batch([text], source, target, style)[0]

    # ---- text to speech ------------------------------------------------- #

    def synthesize(self, text: str, voice_id: str, speed: float, pitch: float, out_path: Path) -> None:
        ssml = self._ssml(text, voice_id, speed, pitch)
        raw = http_post(
            f"https://{self.region}.tts.speech.microsoft.com/cognitiveservices/v1",
            ssml.encode("utf-8"),
            {
                "Content-Type": "application/ssml+xml",
                "X-Microsoft-OutputFormat": "audio-24khz-96kbitrate-mono-mp3",
                "Ocp-Apim-Subscription-Key": self.speech_key,
                "User-Agent": "PGRecapServer",
            },
            timeout=180,
        )
        out_path.write_bytes(raw)

    @staticmethod
    def _ssml(text: str, voice_id: str, speed: float, pitch: float) -> str:
        safe = (text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))
        rate = f"{(speed - 1.0) * 100:+.0f}%"
        pitch_pct = f"{(pitch - 1.0) * 50:+.0f}%"
        return (
            '<speak version="1.0" xmlns="http://www.w3.org/2001/10/synthesis" xml:lang="my-MM">'
            f'<voice name="{voice_id}">'
            f'<prosody rate="{rate}" pitch="{pitch_pct}">{safe}</prosody>'
            "</voice></speak>"
        )

    # ---- transcription -------------------------------------------------- #

    def transcribe(self, media: Path, locale: str, workdir: Path) -> list[dict]:
        audio = workdir / "audio.mp3"
        extract_audio(media, audio)
        definition = json.dumps({"locales": [locale], "profanityFilterMode": "None"})
        body, ctype = multipart_body({"definition": definition}, {"audio": audio})
        raw = http_post(
            f"{self.speech_endpoint}/speechtotext/transcriptions:transcribe?api-version=2025-10-15",
            body,
            {"Content-Type": ctype, "Ocp-Apim-Subscription-Key": self.speech_key},
            timeout=900,
        )
        data = json.loads(raw)
        cues = []
        for phrase in data.get("phrases", []):
            text = (phrase.get("text") or "").strip()
            if not text:
                continue
            start = int(phrase.get("offsetMilliseconds", 0))
            cues.append({
                "startMs": start,
                "endMs": start + int(phrase.get("durationMilliseconds", 2000)),
                "text": text,
                "speaker": phrase.get("speaker"),
            })
        if not cues:
            combined = " ".join(p.get("text", "") for p in data.get("combinedPhrases", [])).strip()
            if combined:
                cues.append({"startMs": 0,
                             "endMs": int(data.get("durationMilliseconds", 5000)),
                             "text": combined, "speaker": None})
        return cues


# --------------------------------------------------------------------------- #
# Demo
# --------------------------------------------------------------------------- #

class DemoProvider:
    """
    Lets the whole app be tested without any AI credentials.

    It is deliberately obvious that nothing is really translated or spoken:
      * translate() returns the English text with a DEMO marker in front of it;
      * synthesize() writes a short placeholder tone, never speech;
      * transcribe() returns evenly spaced placeholder lines, each marked DEMO.
    """

    name = "demo"

    @classmethod
    def available(cls) -> bool:
        return True

    def capabilities(self) -> list[str]:
        return ["translate", "tts", "transcribe", "uploads", "dialogue", "demo-no-real-ai"]

    def translate_batch(self, texts: list[str], source: str, target: str, style: str) -> list[str]:
        return [self.translate(t, source, target, style) for t in texts]

    def translate(self, text: str, source: str, target: str, style: str) -> str:
        return f"[DEMO {source}->{target}, not translated] {text}"

    def synthesize(self, text: str, voice_id: str, speed: float, pitch: float, out_path: Path) -> None:
        # Placeholder tone whose length tracks the text, so the app's audio
        # player and progress UI can be exercised. This is NOT speech.
        seconds = max(1.0, min(30.0, len(text) / 14.0 / max(0.25, speed)))
        freq = 392 if voice_id == FEMALE_VOICE else 196   # female tone higher
        freq = int(freq * max(0.5, min(1.5, pitch)))
        run(["ffmpeg", "-y", "-v", "error", "-f", "lavfi",
             "-i", f"sine=frequency={freq}:duration={seconds:.2f}",
             "-af", "volume=0.25,afade=t=in:d=0.1,"
                    f"afade=t=out:st={max(0.0, seconds - 0.2):.2f}:d=0.2",
             "-c:a", "libmp3lame", "-b:a", "96k", str(out_path)])

    def transcribe(self, media: Path, locale: str, workdir: Path) -> list[dict]:
        total = media_duration_ms(media)
        step = 4000
        cues = []
        for i, start in enumerate(range(0, max(total, step), step), start=1):
            end = min(start + step - 200, total if total > 0 else start + step)
            if end <= start:
                break
            cues.append({
                "startMs": start,
                "endMs": end,
                "text": f"[DEMO line {i}] placeholder transcript - no speech recognition ran",
                "speaker": 1 if i % 2 else 2,      # alternating speakers for testing
            })
        return cues


def pick_provider(force: str | None = None):
    """Azure when its keys are present, otherwise the demo provider."""
    if force == "azure" or (force is None and AzureProvider.available()):
        if not AzureProvider.available():
            raise ProviderError("AZURE_SPEECH_KEY and AZURE_SPEECH_REGION must be set for azure mode.")
        return AzureProvider()
    return DemoProvider()
