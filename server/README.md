# PG Recap AI server (reference implementation)

A complete, runnable server for the API in [`../docs/API.md`](../docs/API.md).
**Python standard library only** — no `pip install`, no framework. `ffmpeg` and
`ffprobe` must be on the PATH.

Two modes:

| Mode | What it does | Credentials |
|---|---|---|
| `demo` (default) | Lets you test the whole app end to end. It never pretends to work: translations come back marked `[DEMO ... not translated]`, and the audio is a placeholder tone, not speech. | none |
| `azure` | Real Burmese translation, transcription and voice via Azure AI. | Azure keys |

## Run it

```bash
cd server
python3 pg_recap_server.py                      # demo mode on port 8080
python3 pg_recap_server.py --port 8099          # another port
PG_RECAP_API_KEY=my-secret python3 pg_recap_server.py    # require an API key
```

Real AI:

```bash
export AZURE_SPEECH_KEY=...          # Azure AI Speech resource key
export AZURE_SPEECH_REGION=southeastasia
export AZURE_TRANSLATOR_KEY=...      # Azure AI Translator resource key
# export AZURE_TRANSLATOR_REGION=... # defaults to AZURE_SPEECH_REGION
python3 pg_recap_server.py --mode azure
```

If a key is missing, the server says so instead of inventing a result:
`AZURE_TRANSLATOR_KEY is not set, so translation is unavailable.`

### Connect the app

Put the server's address in the app's **Settings** screen, then press **Test**.
On a phone and computer on the same Wi-Fi, use the computer's LAN address:

```bash
python3 pg_recap_server.py --public-url http://192.168.1.5:8080
```

`--public-url` matters because it is what the server writes into `resultUrl`,
which the app follows to download audio and subtitle files.

## Endpoints

| Method | Path | Purpose |
|---|---|---|
| GET | `/v1/health` | status, mode (`demo`/`azure`) and capabilities. Open, no key needed |
| GET | `/v1/voices` | the Burmese voices: `my-MM-ThihaNeural` (male), `my-MM-NilarNeural` (female) |
| POST | `/v1/translate` | English → Burmese for one piece of text |
| POST | `/v1/tts` | one voice reads text → job → mp3 |
| POST | `/v1/tts/dialogue` | **male and female voices taking turns** in one mp3 |
| POST | `/v1/transcribe` | subtitles straight from the video's own audio → job → `.srt` |
| GET | `/v1/jobs/{id}` | job status and progress |
| POST | `/v1/uploads` | start or **resume** a chunked video upload |
| PUT | `/v1/uploads/{id}/chunks/{n}` | one chunk, raw bytes |
| POST | `/v1/uploads/{id}/complete` | join the chunks into the video |
| GET | `/v1/files/{name}` | download a finished `.mp3`, `.srt` or `.json` |

### Alternating voices

```bash
curl -X POST http://127.0.0.1:8080/v1/tts/dialogue \
  -H 'Content-Type: application/json' -d '{
    "lines": [
      {"text": "First speaker says this."},
      {"text": "Then the other one answers."},
      {"text": "And the first one replies."}
    ],
    "gapMs": 300
  }'
```

With no `voiceId` on a line the voices alternate, starting with the male voice
(`"startWithFemale": true` flips that). Set `voiceId` on a line to choose
yourself. The response is a job; poll it, then download `resultUrl`.

### Subtitles from the video's audio

Upload the video, then:

```bash
curl -X POST http://127.0.0.1:8080/v1/transcribe \
  -H 'Content-Type: application/json' \
  -d '{"uploadId": "up_...", "sourceLang": "en", "translateTo": "my"}'
```

The job produces two files: `<jobId>.srt` (import it in the app's subtitle
editor) and `<jobId>.json`, which carries the same lines plus a `speaker`
number and a `voiceId` per line, so the dialogue endpoint can voice each line
with the matching speaker.

Audio is extracted with ffmpeg to mono 16 kHz MP3 before it is sent upstream,
so a 2-hour video stays well inside Azure's 500 MB / 5-hour limits.

## What this server does not do

It takes videos **you** upload from the app. It does not download videos from
YouTube or any other site, and it has no feature for avoiding copyright
detection. Uploading someone else's video without their permission is
infringement whatever tool is used.

## Limits it enforces

- Video length: 2 hours, matching the app.
- Chunk size: 32 MB maximum per chunk (the app uses 8 MB).
- JSON body: 2 MB maximum.
- Dialogue: 400 lines per request.

## Notes before putting it on the internet

This is a reference server, good for your own machine or a private network. For
a public deployment, add TLS (a reverse proxy such as Caddy or nginx), set
`PG_RECAP_API_KEY`, and put jobs and uploads in a real store — they are kept in
memory here, so a restart forgets them (the uploaded files themselves stay on
disk).
