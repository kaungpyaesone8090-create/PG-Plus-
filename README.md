# PG Recap (PG-Plus-)

PG Plus Android app — **PG Recap** is a video recap studio for turning English videos
into Burmese (မြန်မာ) subtitles and voice-overs.

Kotlin · Jetpack Compose · Material 3 · dark theme with purple glow · minSdk 26 (Android 8.0+)

## What works now (MVP)

- Import videos from the phone (up to **2 hours**); the file is streamed, never copied into memory
- Video preview player (Media3 ExoPlayer)
- Projects list saved on the device
- **Burmese subtitle editor**: add / edit / split / delete lines, import and export `.srt`
- Screens for **EN → Burmese AI translation**, **Burmese AI voice** with voice / speed / pitch options, and an **AI Tools** hub
- **Settings**: AI server URL + API key + connection test
- Background, resumable, chunked video upload to the AI server

## What needs the AI server

Translation, transcription and voice generation run on an AI server that is **not part of
this repository yet**. Until you add a server URL in Settings, those buttons report
"AI server is not connected" — nothing is faked. The server contract is in
[`docs/API.md`](docs/API.md).

## Build the APK

### Fastest — direct download

Open this link on your phone and install:
**https://github.com/kaungpyaesone8090-create/PG-Plus-/releases/download/apk-latest/PG-Recap-debug.apk**

It is rebuilt automatically on every push to `main` or `pg-recap-mvp`.

### Option A — GitHub Actions artifact (no Android Studio needed)

Every push runs `.github/workflows/android-build.yml`.

1. Open the repository on GitHub → **Actions** tab.
2. Click the latest **Android APK build** run with a green tick.
3. Under **Artifacts**, download **PG-Recap-debug-apk** (a zip) and unzip it.
4. Copy `app-debug.apk` to your phone and open it (allow "Install unknown apps" when asked).

You can also start a build by hand: Actions → Android APK build → **Run workflow**.

### Option B — Android Studio

1. Install Android Studio (Ladybug 2024.2 or newer).
2. **File → Open** → choose this folder; wait for Gradle sync.
3. **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
4. The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

### Option C — command line

Needs JDK 17 and the Android SDK (`ANDROID_HOME` set, or a `local.properties` with `sdk.dir=...`).

```bash
./gradlew assembleDebug          # debug APK
./gradlew testDebugUnitTest      # unit tests
./gradlew assembleRelease        # release APK (signed with the debug key — testing only)
```

Before publishing on Google Play, create your own signing key and replace the
`signingConfig` line in `app/build.gradle.kts`.

## Project layout

```
app/src/main/java/com/pgrecap/app/
├── data/
│   ├── project/     video projects (stored as JSON)
│   ├── subtitle/    subtitle cues, .srt parser/writer
│   ├── video/       video metadata (duration, size, resolution)
│   ├── settings/    server URL + API key (DataStore)
│   └── remote/      AiService interface, Retrofit client, "not connected" fallback
├── work/            background chunked upload (WorkManager)
├── di/              simple dependency container
└── ui/              Compose screens: home, project, subtitles, translate, voice, tools, settings
```

---

## မြန်မာလို အကျဉ်း

**APK ရယူနည်း (အလွယ်ဆုံး)** — GitHub မှာ **Actions** tab ကိုဖွင့်ပါ → အစိမ်းရောင် အမှန်ခြစ်ပါတဲ့
နောက်ဆုံး **Android APK build** ကိုနှိပ်ပါ → **Artifacts** အောက်က **PG-Recap-debug-apk** ကို
download လုပ်ပြီး zip ဖြေပါ → `app-debug.apk` ကို ဖုန်းထဲထည့်ပြီး install လုပ်ပါ။

**AI အပိုင်း** — ဘာသာပြန်ခြင်း၊ စာတန်းထိုးအလိုအလျောက်ထုတ်ခြင်း၊ AI အသံထုတ်ခြင်းတို့ဟာ AI server
ချိတ်ပြီးမှ အလုပ်လုပ်ပါမယ်။ Settings မှာ server URL မထည့်ရသေးခင် "AI server is not connected"
လို့ ရိုးရိုးသားသား ပြပါမယ်။ Server လုပ်ရမယ့်ပုံစံကို `docs/API.md` မှာ ကြည့်ပါ။

## Run the AI server

[`server/`](server/) holds a working reference server for the AI features:
Python standard library only, no `pip install`.

```bash
cd server
python3 pg_recap_server.py --public-url http://<your-computer-ip>:8080
```

It starts in **demo mode**, which needs no credentials and lets you test the
whole app — but it marks its output clearly and never pretends to translate or
speak. With Azure AI keys (`--mode azure`) it does real Burmese translation,
transcription and voice, including male and female voices taking turns. See
[`server/README.md`](server/README.md).

PG Recap works on videos you own or have permission to use. It has no YouTube
downloader and no feature for avoiding copyright detection.
