# PG Recap — AI server API (v1)

The Android app does **no AI processing on the phone**. Translation, transcription and
voice generation are sent to an AI server that you run. This document is the contract
the server must implement. The app code for it lives in
`app/src/main/java/com/pgrecap/app/data/remote/`.

Until a server URL is saved in **Settings**, the app uses `NotConnectedAiService`, which
returns a clear "AI server is not connected" error for every AI action. Nothing is faked.

## Basics

- Base URL: whatever the user types in Settings, e.g. `https://api.example.com/`
  (paths below are appended to it).
- Format: JSON, UTF-8. Burmese text is **Unicode** (not Zawgyi).
- Auth: if an API key is set, every request has `Authorization: Bearer <key>`.
  Return `401`/`403` for a bad key; the app tells the user to check it.
- Every request also carries `X-Client: PGRecap-Android`.
- Unknown JSON fields are ignored by the app, so you can add fields freely.

## Health

`GET /v1/health` → `200`

```json
{ "status": "ok", "version": "0.1.0", "capabilities": ["translate", "tts", "transcribe"] }
```

Used by the **Test** button in Settings.

## Translation (English → Burmese)

`POST /v1/translate`

```json
{ "text": "He finally opens the door...", "sourceLang": "en", "targetLang": "my", "style": "recap" }
```

`style` is one of `natural`, `recap`, `formal`, `casual`.

Response:

```json
{ "translatedText": "သူ နောက်ဆုံးမှာ တံခါးကို ဖွင့်လိုက်တယ်..." }
```

The subtitle editor calls this once per subtitle line.

## Voices

`GET /v1/voices`

```json
{ "voices": [ { "id": "my-female-calm", "name": "Hnin · Calm", "gender": "female", "language": "my", "style": "Soft, clear" } ] }
```

If this succeeds the app replaces its sample voice list with yours.

## Text-to-speech (Burmese voice)

`POST /v1/tts`

```json
{ "text": "မင်္ဂလာပါ", "voiceId": "my-female-calm", "speed": 1.0, "pitch": 1.0, "language": "my" }
```

Returns a **job** (see Jobs). When finished, `resultUrl` should point to the audio file.

## Video upload (chunked, resumable)

Videos can be up to 2 hours and several GB, so they are uploaded in **8 MB chunks**
by a background job that survives the app being closed.

1. `POST /v1/uploads`

   ```json
   { "clientKey": "<project id>", "fileName": "movie.mp4", "sizeBytes": 2147483648, "chunkSize": 8388608 }
   ```

   Response:

   ```json
   { "uploadId": "up_123", "nextChunkIndex": 0, "completed": false }
   ```

   **Resume rule:** if an unfinished upload with the same `clientKey` already exists,
   return it with `nextChunkIndex` = number of chunks you already stored. The app then
   skips those bytes and continues.

2. `PUT /v1/uploads/{uploadId}/chunks/{index}` — body is raw bytes
   (`application/octet-stream`), chunk `index` starts at 0. Return any `2xx`.
   The last chunk may be smaller than `chunkSize`.

3. `POST /v1/uploads/{uploadId}/complete` → `{ "uploadId": "up_123", "completed": true }`

On network errors the app retries automatically (up to 5 times, exponential back-off).

## Transcription (+ optional translation)

`POST /v1/transcribe`

```json
{ "uploadId": "up_123", "sourceLang": "en", "translateTo": "my" }
```

Returns a job. When finished, `resultUrl` should point to an `.srt` file — the app's
subtitle editor already imports `.srt`.

## Jobs

Long tasks return immediately with a job and the app polls it:

`GET /v1/jobs/{jobId}`

```json
{ "jobId": "job_9", "status": "running", "progress": 0.42, "resultUrl": null, "error": null }
```

`status` is one of `queued`, `running`, `succeeded`, `failed`.

## Alternating male / female voices

`POST /v1/tts/dialogue`

```json
{
  "lines": [
    { "text": "First speaker says this." },
    { "text": "Then the other one answers." },
    { "text": "And the first one replies.", "voiceId": "my-MM-ThihaNeural" }
  ],
  "gapMs": 300,
  "startWithFemale": false,
  "speed": 1.0,
  "pitch": 1.0
}
```

Returns a **job** whose `resultUrl` is one audio file with the lines read in
order. A line without a `voiceId` alternates automatically, starting with the
male voice unless `startWithFemale` is true. At most 400 lines per request.

The two Burmese voices are `my-MM-ThihaNeural` (male) and `my-MM-NilarNeural`
(female).

## Downloading results

`GET /v1/files/{name}`

Every finished job's `resultUrl` points here. Serve `audio/mpeg` for `.mp3`,
`application/x-subrip` for `.srt` and JSON for `.json`.

A transcription job writes two files: `<jobId>.srt` and `<jobId>.json`. The JSON
holds the same lines plus a `speaker` number and a `voiceId` per line, so the
dialogue endpoint can read each speaker in their own voice:

```json
{
  "durationMs": 90000,
  "cues": [
    { "startMs": 0, "endMs": 3800, "text": "...", "speaker": 1, "voiceId": "my-MM-ThihaNeural" },
    { "startMs": 4000, "endMs": 7800, "text": "...", "speaker": 2, "voiceId": "my-MM-NilarNeural" }
  ]
}
```

`POST /v1/transcribe` also accepts `"alternateVoices": true` (the default) to
fill in those `voiceId` values.

## A server you can run today

[`server/`](../server/) holds a working implementation of everything above:
Python standard library only, with a demo mode that needs no credentials and an
Azure mode for real translation, transcription and Burmese speech. See
[`server/README.md`](../server/README.md).

## What is wired up in the app today

| Feature | App side | Needs server |
|---|---|---|
| Health check | Done (Settings → Test) | `GET /v1/health` |
| Text translation | Done (Translate screen) | `POST /v1/translate` |
| Translate all subtitle lines | Done (Subtitle editor) | `POST /v1/translate` |
| Voice list | Done (Voice screen) | `GET /v1/voices` |
| Start TTS job | Done (Voice screen) | `POST /v1/tts` |
| Video upload | Done (Project screen, background) | `/v1/uploads/...` |
| Alternating male/female voices | Server done; app UI to be added | `POST /v1/tts/dialogue` |
| Start transcription, poll jobs, download results, play audio | API client ready, app UI to be added | `/v1/transcribe`, `/v1/jobs`, `/v1/files` |
