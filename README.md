# SAWAN – CUTIEE v2.0

A grumpy-cute, fluffy grey-white Hindi/Hinglish voice assistant featuring genuine offline wake-word detection (**“Dalal”**), persistent multi-turn conversations (until **“So jao”**), a **transparent cat-only draggable floating overlay**, full **Voice Customization**, and strict payment/banking safety blocks.

- **Public Web Preview (AI Studio):** https://ais-pre-wlvu2uelt2igs3arhx6xev-684903617116.asia-northeast1.run.app
- **Android Package Name:** `com.sawan.cutiee`
- **APK Build Status:** **No APK binary is currently included in this repository.** The AI Studio build container does not include Java/JDK, Gradle, or the Android SDK. Build the debug or signed release APK locally in Android Studio or automatically via the included GitHub Actions release workflow (`.github/workflows/android-release.yml`).

---

## Features

### Android App (`android/`)
- **Genuine Offline Wake-Word Detection (`VoskWakeWordEngine.kt`, `WakeWordMatcher.kt`)**:
  - Uses `com.alphacephei:vosk-android:0.3.75@aar` and `net.java.dev.jna:jna:5.18.1@aar` with `vosk-model-small-hi-0.22`.
  - Pre-compiled word-boundary regex matchers detect **“Dalal” / “दलाल”** (and phonetic variants `दलल`, `डलाल`, `dalaal`) anywhere inside normal sentences — 100% offline.
- **Persistent 3-State Conversation Mode (`CutieeForegroundService.kt`, `AssistantState.kt`)**:
  - `SLEEP` (offline wake-word only) → `WAKE` (fast 140ms transition) → `ACTIVE` (continuous multi-turn conversation without repeating “Dalal”) → returns to `SLEEP` only on **“So jao” / “सो जाओ”**.
  - Runs inside a properly declared `android:foregroundServiceType="microphone"` Foreground Service with ongoing notification and **Pause / Resume / Stop** actions.
- **Transparent Cat-Only Floating Overlay (`FloatingCatView.kt`, `FloatingCatOverlayManager.kt`)**:
  - Uses a tight `PixelFormat.TRANSLUCENT` `WindowManager` overlay (`SYSTEM_ALERT_WINDOW`) with `dimAmount = 0f`.
  - Shows **only** the animated fluffy grey-white cat with her pink bow and golden bell — **no card, no background, no borders, no rings, no shadows, no text labels**.
  - Animates blinking, subtle eye movement, idle breathing, tail swish, bell jiggle, and TTS-synced mouth movement. Draggable anywhere on screen; appears on “Dalal” and fades away on “So jao”.
- **Voice Customization (`VoiceSettings.kt`, `HindiVoiceEngine.kt`, `VoiceSettingsSheet.kt`)**:
  - Enumerates real installed Android Hindi (`hi-IN`) TTS voices (with honest messages when a voice pack is missing).
  - Five expressive styles: **Cute**, **Natural**, **Soft**, **Sweet**, and **Mature** with live preview buttons.
  - Adjustable **Pitch** (`0.70x–1.45x`) and **Speech Speed** (`0.70x–1.40x`), persisted permanently in `SharedPreferences` and applied to all responses including the floating cat overlay.
- **Safety Guardrails (`ActionSafetyGuard.kt`)**:
  - Explicit confirmation dialog before opening dialer (`ACTION_DIAL`), SMS (`ACTION_SENDTO`), or alarm (`ACTION_SET_ALARM`) intents.
  - Strictly blocks all payments, UPI, banking, OTP, CVV, card, and purchase requests.
- **Performance & Lifecycle Safety**:
  - Pre-compiled regex matchers, duplicate partial transcript filtering, pre-warmed TTS engine, real `elapsedRealtime()` latency readouts, Android 13+ `POST_NOTIFICATIONS`, Android 15 edge-to-edge insets, and battery optimization exemption prompt.

### Web Companion & Source Exporter (`src/`, `server.ts`)
- Live interactive companion mirroring the `SLEEP → WAKE → ACTIVE` conversation loop, **transparent floating cat preview**, **Voice Customization** tab (`localStorage` persistence), **Android Source** explorer, and **ZIP download** (`/api/download-android-zip`).
- **Low-Latency Streaming Backend (`server.ts`)**:
  - SSE streaming endpoint (`POST /api/chat/stream`) using `gemini-3.5-flash-lite` (`minimal` thinking) as primary with `gemini-helium` fallback.
  - Sentence-chunked TTS playback with parallel audio pre-fetching, in-memory LRU chat & TTS caches, HTTP keep-alive reuse, and a 10s slow-network offline fallback.
  - **Measured Server Latencies (workspace benchmark):**
    | Path | TTFT | Total |
    | --- | --- | --- |
    | Financial guardrail block | `47 ms` | `48 ms` |
    | Fresh streamed AI reply (`gemini-3.5-flash-lite`) | `804 ms` | `1,011 ms` |
    | Cached safe repeat query | `5 ms` | `5 ms` |
  - *Note: Real Android hardware mic-to-TTS latency has not yet been measured on a physical device.*

---

## Repository Structure

```text
.
├── android/                         # Complete Android Studio project (com.sawan.cutiee)
│   ├── app/
│   │   ├── build.gradle.kts         # Vosk, JNA, Compose, optional env/keystore release signing
│   │   ├── proguard-rules.pro
│   │   └── src/main/
│   │       ├── AndroidManifest.xml
│   │       ├── assets/README-MODEL.md
│   │       ├── java/com/sawan/cutiee/
│   │       └── res/
│   ├── gradle/wrapper/gradle-wrapper.properties
│   ├── build.gradle.kts
│   ├── settings.gradle.kts
│   ├── gradle.properties
│   ├── .gitignore
│   └── README.md
├── .github/workflows/
│   └── android-release.yml          # Automated APK build & GitHub Release workflow
├── docs/
│   └── RELEASE_CHECKLIST.md         # Release naming, signing & SHA-256 checklist
├── src/                             # React + Vite + Tailwind v4 web companion
├── server.ts                        # Express SSE streaming API, TTS cache & ZIP exporter
├── .env.example                     # Safe placeholder environment variables (no secrets)
├── .gitignore
├── LICENSE                          # MIT License
└── README.md
```

---

## Android Build Instructions

### 1. Add the Offline Hindi Vosk Model (~42 MB)
Download the official Hindi model and extract its folders (`am/`, `conf/`, `graph/`, `ivector/`) into `android/app/src/main/assets/model-hi/`:

```bash
curl -L -o vosk-model-small-hi-0.22.zip \
  https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip
unzip vosk-model-small-hi-0.22.zip -d android/app/src/main/assets/model-hi/
```

The Gradle task `generateVoskModelUuid` automatically generates the `uuid` marker required by `StorageService.unpack()` (supporting both flat and nested `vosk-model-small-hi-0.22/` extraction).

### 2. Build a Debug APK
Open `android/` in **Android Studio** (Koala / Ladybug or newer) or run:

```bash
cd android
./gradlew assembleDebug
```

Expected output path:
```text
android/app/build/outputs/apk/debug/app-debug.apk
```

### 3. Build a Signed Release APK (Local or CI)
Never commit `.jks` keystores or passwords. Supply credentials via an untracked `android/keystore.properties` file **or** environment variables:

```properties
# android/keystore.properties (gitignored)
storeFile=/absolute/path/to/cutiee-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=YOUR_KEY_ALIAS
keyPassword=YOUR_KEY_PASSWORD
```

Or via environment variables:
```bash
export ANDROID_KEYSTORE_PATH=/absolute/path/to/cutiee-release.jks
export ANDROID_KEYSTORE_PASSWORD=YOUR_STORE_PASSWORD
export ANDROID_KEY_ALIAS=YOUR_KEY_ALIAS
export ANDROID_KEY_PASSWORD=YOUR_KEY_PASSWORD

cd android
./gradlew assembleRelease
```

Expected signed output path:
```text
android/app/build/outputs/apk/release/app-release.apk
```

---

## GitHub Releases (Automated CI)

Push a version tag (e.g., `v2.0.0`) or manually run **Actions → Android APK Release**:
- **Without signing secrets:** builds and uploads `SAWAN-CUTIEE-v2.0.0-debug.apk` with SHA-256 checksum.
- **With signing secrets** (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`): builds, signs, checksums, and attaches `SAWAN-CUTIEE-v2.0.0-release.apk` to the GitHub Release.

See [docs/RELEASE_CHECKLIST.md](docs/RELEASE_CHECKLIST.md) for full details.

---

## Web Companion Setup

```bash
cp .env.example .env
# Set your own GEMINI_API_KEY in .env (never commit .env)
npm install
npm run dev
```

Production build:
```bash
npm run build
npm start
```

---

## Privacy & Security

- Zero API keys, tokens, keystores, or personal credentials are stored in this repository.
- Offline wake-word detection runs entirely on-device using Vosk with zero internet dependency.
- All financial actions (UPI, banking, payments, OTP, cards, purchases) are strictly blocked on both Android and server endpoints.
- Sensitive actions (calls, SMS, alarms) always require explicit user confirmation before launching system intents.

---

## License

Released under the [MIT License](LICENSE).
Vosk speech recognition is licensed under Apache 2.0 by Alpha Cephei.
