# SAWAN – CUTIEE v2.0 (Android Studio Project)

Package name: `com.sawan.cutiee`  
Public web companion: https://ais-pre-wlvu2uelt2igs3arhx6xev-684903617116.asia-northeast1.run.app

## Implemented in Kotlin Source
- **Genuine offline wake-word engine (`VoskWakeWordEngine.kt`, `WakeWordMatcher.kt`)**:
  Uses `com.alphacephei:vosk-android:0.3.75@aar` + `net.java.dev.jna:jna:5.18.1@aar` with `vosk-model-small-hi-0.22`.
  Detects `"Dalal"` / `"दलाल"` (plus phonetic variants) anywhere inside normal sentences with pre-compiled word-boundary regexes and partial-result deduplication — 100% offline.
- **Persistent 3-state conversation loop (`CutieeForegroundService.kt`, `AssistantState.kt`)**:
  `SLEEP` (wake-word only) → `WAKE` (140ms transition) → `ACTIVE` (continuous multi-turn conversation without repeating `"Dalal"`) → `SLEEP` on `"So jao"` / `"सो जाओ"`.
- **Foreground Service & Persistent Notification**:
  Declared with `android:foregroundServiceType="microphone"`, `FOREGROUND_SERVICE_MICROPHONE`, and ongoing notification with **Pause / Resume / Stop** actions.
- **Transparent Cat-Only Floating Overlay (`FloatingCatView.kt`, `FloatingCatOverlayManager.kt`)**:
  Hardware-accelerated, draggable `PixelFormat.TRANSLUCENT` window (`dimAmount = 0f`) rendering **only** the fluffy grey-white cat with pink bow and golden bell — no card, no background, no borders, no rings, no shadows, and no text labels. Supports blinking, eye movement, idle breathing, tail swish, bell jiggle, TTS-synced mouth movement, entrance spring, and sleep fade-out.
- **Voice Customization (`VoiceSettings.kt`, `HindiVoiceEngine.kt`, `VoiceSettingsSheet.kt`)**:
  Enumerates installed Android Hindi (`hi-IN`) TTS voices, supports **Cute**, **Natural**, **Soft**, **Sweet**, and **Mature** styles with live preview buttons, adjustable pitch (`0.70x–1.45x`) and speech speed (`0.70x–1.40x`), honest unavailable-voice notices, and permanent `SharedPreferences` storage applied across all responses including the floating cat overlay.
- **Safety Guardrails (`ActionSafetyGuard.kt`)**:
  Explicit confirmation dialog before calls (`ACTION_DIAL`), SMS (`ACTION_SENDTO`), and alarms (`ACTION_SET_ALARM`). Strictly blocks all payments, banking, UPI, OTP, CVV, card, and purchase commands.
- **Modern Black & Neon-Pink UI + Real Latency Readout (`MainActivity.kt`)**:
  Segmented `Assistant` / `Voice Settings` tabs, Android 15 edge-to-edge insets, runtime permissions, battery optimization prompt, and real `elapsedRealtime()` reply/TTS latency display.

## Honest Build Status
No APK binary (debug or release) was compiled inside the AI Studio web container because Java/JDK, Gradle, and the Android SDK are not installed there.

### Build Debug APK Locally
1. Download `vosk-model-small-hi-0.22.zip` and extract into `app/src/main/assets/model-hi/` (see `app/src/main/assets/README-MODEL.md`).
2. Open this folder in **Android Studio** (Koala / Ladybug or newer) and sync Gradle.
3. Run `./gradlew assembleDebug`.
4. Output path: `app/build/outputs/apk/debug/app-debug.apk`.

### Build Signed Release APK Locally
Provide signing credentials via an untracked `keystore.properties` file or environment variables (`ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`), then run:
```bash
./gradlew assembleRelease
```
Output path: `app/build/outputs/apk/release/app-release.apk`.
