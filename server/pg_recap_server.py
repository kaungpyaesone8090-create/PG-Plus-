#!/usr/bin/env python3
"""
PG Recap AI server - reference implementation of docs/API.md.

Standard library only (plus ffmpeg on PATH), so it runs with:

    python3 pg_recap_server.py                    # demo mode, no credentials
    PG_RECAP_API_KEY=secret python3 pg_recap_server.py
    AZURE_SPEECH_KEY=... AZURE_SPEECH_REGION=... AZURE_TRANSLATOR_KEY=... \
        python3 pg_recap_server.py --mode azure

Options:
    --host 0.0.0.0     --port 8080     --data ./pg-recap-data
    --public-url http://192.168.1.5:8080   (used to build resultUrl values)
"""

from __future__ import annotations

import argparse
import json
import re
import shutil
import threading
import time
import urllib.parse
import traceback
import uuid
from concurrent.futures import ThreadPoolExecutor
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

import providers
import youtube_info
from providers import ProviderError
from youtube_info import YouTubeError

VERSION = "0.1.0"
MAX_JSON_BYTES = 2 * 1024 * 1024
MAX_CHUNK_BYTES = 32 * 1024 * 1024
MAX_VIDEO_MS = 2 * 60 * 60 * 1000          # the app's 2-hour limit


# --------------------------------------------------------------------------- #
# state
# --------------------------------------------------------------------------- #

class Store:
    """Jobs and upload sessions. Kept in memory; files live on disk."""

    def __init__(self, data_dir: Path) -> None:
        self.data_dir = data_dir
        self.uploads_dir = data_dir / "uploads"
        self.results_dir = data_dir / "results"
        for d in (self.uploads_dir, self.results_dir):
            d.mkdir(parents=True, exist_ok=True)
        self._lock = threading.Lock()
        self._jobs: dict[str, dict] = {}
        self._uploads: dict[str, dict] = {}
        self._by_client_key: dict[str, str] = {}

    # ---- jobs ---------------------------------------------------------- #

    def new_job(self, kind: str) -> str:
        job_id = f"job_{uuid.uuid4().hex[:12]}"
        with self._lock:
            self._jobs[job_id] = {
                "jobId": job_id, "kind": kind, "status": "queued",
                "progress": 0.0, "resultUrl": None, "error": None,
                "createdAt": time.time(),
            }
        return job_id

    def update_job(self, job_id: str, **fields) -> None:
        with self._lock:
            job = self._jobs.get(job_id)
            if job:
                job.update(fields)

    def get_job(self, job_id: str) -> dict | None:
        with self._lock:
            job = self._jobs.get(job_id)
            return dict(job) if job else None

    # ---- uploads ------------------------------------------------------- #

    def start_upload(self, client_key: str, file_name: str, size: int, chunk_size: int) -> dict:
        with self._lock:
            existing_id = self._by_client_key.get(client_key)
            if existing_id and existing_id in self._uploads:
                session = self._uploads[existing_id]
                if session["sizeBytes"] == size and session["chunkSize"] == chunk_size:
                    session["nextChunkIndex"] = self._count_chunks(existing_id)
                    return dict(session)
                self._discard(existing_id)

            upload_id = f"up_{uuid.uuid4().hex[:12]}"
            (self.uploads_dir / upload_id / "chunks").mkdir(parents=True, exist_ok=True)
            session = {
                "uploadId": upload_id, "clientKey": client_key,
                "fileName": file_name, "sizeBytes": size, "chunkSize": chunk_size,
                "nextChunkIndex": 0, "completed": False,
            }
            self._uploads[upload_id] = session
            self._by_client_key[client_key] = upload_id
            return dict(session)

    def _count_chunks(self, upload_id: str) -> int:
        chunks = self.uploads_dir / upload_id / "chunks"
        index = 0
        while (chunks / f"{index:06d}.part").exists():
            index += 1
        return index

    def _discard(self, upload_id: str) -> None:
        session = self._uploads.pop(upload_id, None)
        if session:
            self._by_client_key.pop(session["clientKey"], None)
        shutil.rmtree(self.uploads_dir / upload_id, ignore_errors=True)

    def session(self, upload_id: str) -> dict | None:
        with self._lock:
            session = self._uploads.get(upload_id)
            return dict(session) if session else None

    def save_chunk(self, upload_id: str, index: int, body: bytes) -> None:
        chunk_dir = self.uploads_dir / upload_id / "chunks"
        tmp = chunk_dir / f"{index:06d}.tmp"
        tmp.write_bytes(body)
        tmp.replace(chunk_dir / f"{index:06d}.part")
        with self._lock:
            session = self._uploads.get(upload_id)
            if session:
                session["nextChunkIndex"] = self._count_chunks(upload_id)

    def finish_upload(self, upload_id: str) -> dict:
        """Join the chunks into one file without loading it into memory."""
        session = self.session(upload_id)
        if session is None:
            raise KeyError(upload_id)
        target_dir = self.uploads_dir / upload_id
        chunk_dir = target_dir / "chunks"
        suffix = Path(session["fileName"]).suffix or ".mp4"
        video = target_dir / f"video{suffix}"
        with open(video, "wb") as out:
            index = 0
            while True:
                part = chunk_dir / f"{index:06d}.part"
                if not part.exists():
                    break
                with open(part, "rb") as src:
                    shutil.copyfileobj(src, out, length=1024 * 1024)
                index += 1
        if index == 0:
            video.unlink(missing_ok=True)
            raise ProviderError("No chunks were uploaded, so there is nothing to finish.")
        shutil.rmtree(chunk_dir, ignore_errors=True)
        with self._lock:
            live = self._uploads.get(upload_id)
            if live:
                live["completed"] = True
                live["nextChunkIndex"] = index
                live["path"] = str(video)
        return {"uploadId": upload_id, "nextChunkIndex": index, "completed": True}

    def upload_path(self, upload_id: str) -> Path | None:
        session = self.session(upload_id)
        if not session or not session.get("path"):
            return None
        path = Path(session["path"])
        return path if path.exists() else None


# --------------------------------------------------------------------------- #
# work
# --------------------------------------------------------------------------- #

class Engine:
    def __init__(self, store: Store, provider, public_url: str) -> None:
        self.store = store
        self.provider = provider
        self.public_url = public_url.rstrip("/")
        self.pool = ThreadPoolExecutor(max_workers=3, thread_name_prefix="job")

    def result_url(self, name: str) -> str:
        return f"{self.public_url}/v1/files/{name}"

    def submit(self, job_id: str, fn, *args) -> None:
        self.pool.submit(self._run, job_id, fn, *args)

    def _run(self, job_id: str, fn, *args) -> None:
        self.store.update_job(job_id, status="running", progress=0.02)
        try:
            name = fn(job_id, *args)
            self.store.update_job(job_id, status="succeeded", progress=1.0,
                                  resultUrl=self.result_url(name))
        except ProviderError as e:
            self.store.update_job(job_id, status="failed", error=str(e))
        except Exception as e:                      # noqa: BLE001 - report, don't crash
            traceback.print_exc()
            self.store.update_job(job_id, status="failed",
                                  error=f"{e.__class__.__name__}: {e}")

    # ---- single voice --------------------------------------------------- #

    def tts(self, job_id: str, text: str, voice_id: str, speed: float, pitch: float) -> str:
        out = self.store.results_dir / f"{job_id}.mp3"
        self.provider.synthesize(text, voice_id, speed, pitch, out)
        return out.name

    # ---- alternating male / female dialogue ----------------------------- #

    def dialogue(self, job_id: str, lines: list[dict], speed: float, pitch: float, gap_ms: int) -> str:
        work = self.store.results_dir / f"{job_id}_parts"
        work.mkdir(parents=True, exist_ok=True)
        pieces: list[Path] = []
        try:
            for i, line in enumerate(lines):
                part = work / f"{i:04d}.mp3"
                self.provider.synthesize(line["text"], line["voiceId"], speed, pitch, part)
                pieces.append(part)
                self.store.update_job(job_id, progress=round((i + 1) / len(lines) * 0.9, 3))

            out = self.store.results_dir / f"{job_id}.mp3"
            if len(pieces) == 1 and gap_ms <= 0:
                shutil.move(str(pieces[0]), out)
            else:
                # concat with a short silence between speakers
                inputs: list[str] = []
                filters: list[str] = []
                for i, part in enumerate(pieces):
                    inputs += ["-i", str(part)]
                    pad = f",apad=pad_dur={gap_ms / 1000:.3f}" if gap_ms > 0 and i < len(pieces) - 1 else ""
                    filters.append(f"[{i}:a]aresample=24000{pad}[a{i}]")
                concat = "".join(f"[a{i}]" for i in range(len(pieces)))
                graph = ";".join(filters) + f";{concat}concat=n={len(pieces)}:v=0:a=1[out]"
                providers.run(["ffmpeg", "-y", "-v", "error", *inputs,
                               "-filter_complex", graph, "-map", "[out]",
                               "-c:a", "libmp3lame", "-b:a", "96k", str(out)])
            return out.name
        finally:
            shutil.rmtree(work, ignore_errors=True)

    # ---- subtitles straight from the video's own audio ------------------ #

    def transcribe(self, job_id: str, upload_id: str, source_lang: str,
                   translate_to: str | None, alternate_voices: bool) -> str:
        video = self.store.upload_path(upload_id)
        if video is None:
            raise ProviderError(f"Upload {upload_id} is not finished, so there is no video to read.")

        duration = providers.media_duration_ms(video)
        if duration > MAX_VIDEO_MS:
            raise ProviderError(
                f"The video is {duration // 60000} minutes long. The limit is 120 minutes."
            )

        work = self.store.results_dir / f"{job_id}_work"
        work.mkdir(parents=True, exist_ok=True)
        try:
            self.store.update_job(job_id, progress=0.15)
            locale = "en-US" if source_lang == "en" else source_lang
            cues = self.provider.transcribe(video, locale, work)
            if not cues:
                raise ProviderError("No speech was found in this video.")
            self.store.update_job(job_id, progress=0.7)

            if translate_to:
                translated = self.provider.translate_batch(
                    [c["text"] for c in cues], source_lang, translate_to, "recap"
                )
                for cue, text in zip(cues, translated):
                    cue["text"] = text
                self.store.update_job(job_id, progress=0.92)

            if alternate_voices:
                # Give every other speaker the other voice, so the client can
                # read voiceId per line straight from the JSON.
                for cue in cues:
                    speaker = cue.get("speaker")
                    is_male = (speaker % 2 == 1) if isinstance(speaker, int) else True
                    cue["voiceId"] = providers.MALE_VOICE if is_male else providers.FEMALE_VOICE

            srt = self.store.results_dir / f"{job_id}.srt"
            srt.write_text(providers.cues_to_srt(cues), encoding="utf-8")
            (self.store.results_dir / f"{job_id}.json").write_text(
                json.dumps({"durationMs": duration, "cues": cues}, ensure_ascii=False, indent=2),
                encoding="utf-8",
            )
            return srt.name
        finally:
            shutil.rmtree(work, ignore_errors=True)


# --------------------------------------------------------------------------- #
# HTTP
# --------------------------------------------------------------------------- #

CHUNK_RE = re.compile(r"^/v1/uploads/([\w\-]+)/chunks/(\d+)$")
COMPLETE_RE = re.compile(r"^/v1/uploads/([\w\-]+)/complete$")
JOB_RE = re.compile(r"^/v1/jobs/([\w\-]+)$")
FILE_RE = re.compile(r"^/v1/files/([\w\-.]+)$")

CONTENT_TYPES = {".mp3": "audio/mpeg", ".srt": "application/x-subrip; charset=utf-8",
                 ".json": "application/json; charset=utf-8", ".wav": "audio/wav"}


class Handler(BaseHTTPRequestHandler):
    server_version = f"PGRecapServer/{VERSION}"
    protocol_version = "HTTP/1.1"

    store: Store
    engine: Engine
    api_key: str

    # ---- plumbing ------------------------------------------------------- #

    def log_message(self, fmt: str, *args) -> None:
        print(f"{self.address_string()} - {fmt % args}", flush=True)

    def _send(self, status: int, payload: dict | list, extra: dict | None = None) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def _error(self, status: int, message: str) -> None:
        self._send(status, {"error": message})

    def _authorized(self) -> bool:
        if not self.api_key:
            return True
        header = self.headers.get("Authorization", "")
        return header.strip() == f"Bearer {self.api_key}"

    def _json_body(self) -> dict | None:
        length = int(self.headers.get("Content-Length") or 0)
        if length <= 0:
            return {}
        if length > MAX_JSON_BYTES:
            self._error(HTTPStatus.REQUEST_ENTITY_TOO_LARGE, "JSON body is too large.")
            return None
        try:
            return json.loads(self.rfile.read(length).decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError) as e:
            self._error(HTTPStatus.BAD_REQUEST, f"Body is not valid JSON: {e}")
            return None

    @staticmethod
    def _job_view(job: dict) -> dict:
        return {k: job[k] for k in ("jobId", "status", "progress", "resultUrl", "error")}

    # ---- routes --------------------------------------------------------- #

    def do_GET(self) -> None:                        # noqa: N802
        path = self.path.split("?", 1)[0]

        if path in ("/", "/v1", "/v1/health"):
            if path != "/v1/health" and not self._authorized():
                pass                                  # health stays open for probes
            return self._send(HTTPStatus.OK, {
                "status": "ok",
                "version": VERSION,
                "mode": self.engine.provider.name,
                "capabilities": self.engine.provider.capabilities() + ["youtube-info"],
            })

        if not self._authorized():
            return self._error(HTTPStatus.UNAUTHORIZED, "Missing or wrong API key.")

        if path == "/v1/voices":
            return self._send(HTTPStatus.OK, {"voices": providers.BURMESE_VOICES})

        if path == "/v1/youtube/info":
            return self._youtube_info()

        m = JOB_RE.match(path)
        if m:
            job = self.store.get_job(m.group(1))
            if job is None:
                return self._error(HTTPStatus.NOT_FOUND, "No such job.")
            return self._send(HTTPStatus.OK, self._job_view(job))

        m = FILE_RE.match(path)
        if m:
            return self._send_file(m.group(1))

        self._error(HTTPStatus.NOT_FOUND, f"Unknown path {path}")

    def _youtube_info(self) -> None:
        """Public details for a pasted YouTube link. Reads only, never downloads."""
        query = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
        url = (query.get("url") or query.get("v") or [""])[0]
        if not url.strip():
            return self._error(HTTPStatus.BAD_REQUEST, "Pass the link as ?url=...")
        try:
            return self._send(HTTPStatus.OK, youtube_info.lookup(url))
        except YouTubeError as e:
            return self._error(HTTPStatus.BAD_GATEWAY, str(e))

    def _send_file(self, name: str) -> None:
        target = (self.store.results_dir / name).resolve()
        if self.store.results_dir.resolve() not in target.parents or not target.is_file():
            return self._error(HTTPStatus.NOT_FOUND, "No such file.")
        data = target.read_bytes()
        self.send_response(HTTPStatus.OK)
        self.send_header("Content-Type", CONTENT_TYPES.get(target.suffix, "application/octet-stream"))
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_PUT(self) -> None:                        # noqa: N802
        if not self._authorized():
            return self._error(HTTPStatus.UNAUTHORIZED, "Missing or wrong API key.")
        path = self.path.split("?", 1)[0]
        m = CHUNK_RE.match(path)
        if not m:
            return self._error(HTTPStatus.NOT_FOUND, f"Unknown path {path}")

        upload_id, index = m.group(1), int(m.group(2))
        if self.store.session(upload_id) is None:
            return self._error(HTTPStatus.NOT_FOUND, "No such upload session.")
        length = int(self.headers.get("Content-Length") or 0)
        if length <= 0:
            return self._error(HTTPStatus.BAD_REQUEST, "Empty chunk.")
        if length > MAX_CHUNK_BYTES:
            return self._error(HTTPStatus.REQUEST_ENTITY_TOO_LARGE, "Chunk is too large.")

        remaining = length
        buf = bytearray()
        while remaining > 0:
            part = self.rfile.read(min(remaining, 1024 * 1024))
            if not part:
                break
            buf += part
            remaining -= len(part)
        self.store.save_chunk(upload_id, index, bytes(buf))
        self._send(HTTPStatus.OK, {"uploadId": upload_id, "index": index, "received": len(buf)})

    def do_POST(self) -> None:                       # noqa: N802
        if not self._authorized():
            return self._error(HTTPStatus.UNAUTHORIZED, "Missing or wrong API key.")
        path = self.path.split("?", 1)[0]

        if path == "/v1/translate":
            return self._translate()
        if path == "/v1/tts":
            return self._tts()
        if path == "/v1/tts/dialogue":
            return self._dialogue()
        if path == "/v1/transcribe":
            return self._transcribe()
        if path == "/v1/uploads":
            return self._create_upload()

        m = COMPLETE_RE.match(path)
        if m:
            try:
                return self._send(HTTPStatus.OK, self.store.finish_upload(m.group(1)))
            except KeyError:
                return self._error(HTTPStatus.NOT_FOUND, "No such upload session.")
            except ProviderError as e:
                return self._error(HTTPStatus.BAD_REQUEST, str(e))

        self._error(HTTPStatus.NOT_FOUND, f"Unknown path {path}")

    # ---- handlers ------------------------------------------------------- #

    def _translate(self) -> None:
        body = self._json_body()
        if body is None:
            return
        text = (body.get("text") or "").strip()
        if not text:
            return self._error(HTTPStatus.BAD_REQUEST, "'text' is required.")
        try:
            translated = self.engine.provider.translate(
                text, body.get("sourceLang", "en"), body.get("targetLang", "my"),
                body.get("style", "natural"),
            )
        except ProviderError as e:
            return self._error(HTTPStatus.BAD_GATEWAY, str(e))
        self._send(HTTPStatus.OK, {"translatedText": translated})

    def _voice_or_default(self, voice_id: str | None) -> str | None:
        known = {v["id"] for v in providers.BURMESE_VOICES}
        if not voice_id:
            return providers.MALE_VOICE
        return voice_id if voice_id in known else None

    def _tts(self) -> None:
        body = self._json_body()
        if body is None:
            return
        text = (body.get("text") or "").strip()
        if not text:
            return self._error(HTTPStatus.BAD_REQUEST, "'text' is required.")
        voice = self._voice_or_default(body.get("voiceId"))
        if voice is None:
            return self._error(HTTPStatus.BAD_REQUEST,
                               f"Unknown voiceId. Available: {[v['id'] for v in providers.BURMESE_VOICES]}")
        speed = float(body.get("speed", 1.0) or 1.0)
        pitch = float(body.get("pitch", 1.0) or 1.0)
        job_id = self.store.new_job("tts")
        self.engine.submit(job_id, self.engine.tts, text, voice, speed, pitch)
        self._send(HTTPStatus.ACCEPTED, self._job_view(self.store.get_job(job_id)))

    def _dialogue(self) -> None:
        """Male and female voices taking turns in one audio file."""
        body = self._json_body()
        if body is None:
            return
        raw_lines = body.get("lines")
        if not isinstance(raw_lines, list) or not raw_lines:
            return self._error(HTTPStatus.BAD_REQUEST, "'lines' must be a non-empty list.")
        if len(raw_lines) > 400:
            return self._error(HTTPStatus.BAD_REQUEST, "At most 400 lines per request.")

        start_female = bool(body.get("startWithFemale", False))
        lines: list[dict] = []
        for i, raw in enumerate(raw_lines):
            text = (raw.get("text") if isinstance(raw, dict) else str(raw) or "").strip()
            if not text:
                continue
            given = raw.get("voiceId") if isinstance(raw, dict) else None
            if given:
                voice = self._voice_or_default(given)
                if voice is None:
                    return self._error(HTTPStatus.BAD_REQUEST, f"Unknown voiceId '{given}'.")
            else:
                male_turn = (i % 2 == 1) if start_female else (i % 2 == 0)
                voice = providers.MALE_VOICE if male_turn else providers.FEMALE_VOICE
            lines.append({"text": text, "voiceId": voice})
        if not lines:
            return self._error(HTTPStatus.BAD_REQUEST, "Every line was empty.")

        job_id = self.store.new_job("dialogue")
        self.engine.submit(job_id, self.engine.dialogue, lines,
                           float(body.get("speed", 1.0) or 1.0),
                           float(body.get("pitch", 1.0) or 1.0),
                           int(body.get("gapMs", 250) or 0))
        self._send(HTTPStatus.ACCEPTED, self._job_view(self.store.get_job(job_id)))

    def _transcribe(self) -> None:
        body = self._json_body()
        if body is None:
            return
        upload_id = body.get("uploadId")
        if not upload_id:
            return self._error(HTTPStatus.BAD_REQUEST, "'uploadId' is required.")
        if self.store.upload_path(upload_id) is None:
            return self._error(HTTPStatus.NOT_FOUND, "That upload is unknown or not completed yet.")
        job_id = self.store.new_job("transcribe")
        self.engine.submit(job_id, self.engine.transcribe, upload_id,
                           body.get("sourceLang", "en"),
                           body.get("translateTo", "my"),
                           bool(body.get("alternateVoices", True)))
        self._send(HTTPStatus.ACCEPTED, self._job_view(self.store.get_job(job_id)))

    def _create_upload(self) -> None:
        body = self._json_body()
        if body is None:
            return
        client_key = (body.get("clientKey") or "").strip()
        if not client_key:
            return self._error(HTTPStatus.BAD_REQUEST, "'clientKey' is required.")
        if not re.fullmatch(r"[\w\-]{1,64}", client_key):
            return self._error(HTTPStatus.BAD_REQUEST, "'clientKey' may use letters, digits, - and _ only.")
        try:
            size = int(body.get("sizeBytes", -1))
            chunk = int(body.get("chunkSize", 8 * 1024 * 1024))
        except (TypeError, ValueError):
            return self._error(HTTPStatus.BAD_REQUEST, "'sizeBytes' and 'chunkSize' must be numbers.")
        if chunk <= 0 or chunk > MAX_CHUNK_BYTES:
            return self._error(HTTPStatus.BAD_REQUEST, "'chunkSize' is out of range.")
        name = Path(body.get("fileName") or "video.mp4").name
        session = self.store.start_upload(client_key, name, size, chunk)
        self._send(HTTPStatus.OK, {
            "uploadId": session["uploadId"],
            "nextChunkIndex": session["nextChunkIndex"],
            "completed": session["completed"],
        })


def main() -> None:
    parser = argparse.ArgumentParser(description="PG Recap AI server")
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--data", default="./pg-recap-data")
    parser.add_argument("--mode", choices=["auto", "demo", "azure"], default="auto")
    parser.add_argument("--public-url", default=None)
    args = parser.parse_args()

    provider = providers.pick_provider(None if args.mode == "auto" else args.mode)
    store = Store(Path(args.data).expanduser().resolve())
    public_url = args.public_url or f"http://{'127.0.0.1' if args.host in ('0.0.0.0', '::') else args.host}:{args.port}"
    engine = Engine(store, provider, public_url)

    import os
    Handler.store = store
    Handler.engine = engine
    Handler.api_key = os.environ.get("PG_RECAP_API_KEY", "")

    print(f"PG Recap server {VERSION}")
    print(f"  mode       : {provider.name}" + ("   (no real AI - placeholder output)" if provider.name == "demo" else ""))
    print(f"  listening  : http://{args.host}:{args.port}")
    print(f"  public url : {public_url}")
    print(f"  data dir   : {store.data_dir}")
    print(f"  api key    : {'required' if Handler.api_key else 'not set (open)'}")
    print("  put this public url into the app's Settings screen", flush=True)

    httpd = ThreadingHTTPServer((args.host, args.port), Handler)
    httpd.daemon_threads = True
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        print("\nstopping", flush=True)
    finally:
        httpd.server_close()


if __name__ == "__main__":
    main()
