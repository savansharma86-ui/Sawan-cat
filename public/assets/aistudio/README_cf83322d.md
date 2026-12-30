# SAWAN – CUTIEE v2.0 (Android source)

## Included
- Kotlin + Jetpack Compose dark / neon-pink starter UI
- Hindi speech input through Android's speech-recognition intent
- Hindi Android Text-to-Speech response (voice quality depends on the installed TTS engine)
- A “So jao” response state and a manual Speak/Wake button
- Microphone permission requested at runtime

## Important: what is NOT implemented
This source does **not** contain a real offline “Dalal” wake-word model, continuous background microphone service, persistent listening notification, animated cat artwork, cloud AI backend, or system-wide app automation. The current speech input is a user-triggered one-shot Android recognizer and may use the device's configured recognition service/network. It does not listen after the app is closed.

To make the requested always-on offline wake word real, a compatible on-device keyword-spotting engine and its licensed model file must be integrated and tested on the target phone. Background microphone operation also requires a foreground service, notification permission, microphone foreground-service declarations, and device-specific battery/privacy settings. This starter intentionally does not pretend those features work.

## Build
Open this folder in Android Studio (current stable), allow Gradle sync, then Build > Build Bundle(s) / APK(s) > Build APK(s). No APK was compiled or device-tested as part of this source package.
