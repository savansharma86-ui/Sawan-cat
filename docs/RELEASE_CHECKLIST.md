# GitHub Release Checklist — SAWAN – CUTIEE v2.0

Use this checklist before publishing a public Android APK release on GitHub.

## 1. Repository Secrets (for Signed Release APKs)
Add these under **GitHub Repository → Settings → Secrets and variables → Actions**:
- `ANDROID_KEYSTORE_BASE64`: Base64-encoded `.jks` release keystore (`base64 -w 0 cutiee-release.jks`)
- `ANDROID_KEYSTORE_PASSWORD`: Keystore password
- `ANDROID_KEY_ALIAS`: Signing key alias
- `ANDROID_KEY_PASSWORD`: Signing key password

> Never commit `.jks`, `.keystore`, `keystore.properties`, or `.env` files.

## 2. Expected Release Assets
When a tag like `v2.0.0` is pushed, `.github/workflows/android-release.yml` prepares:
- `SAWAN-CUTIEE-v2.0.0-release.apk` (when signing secrets are configured)
- `SAWAN-CUTIEE-v2.0.0-debug.apk`
- `SHA256SUMS.txt` (SHA-256 integrity checksums for all APKs)

Verify locally after downloading:
```bash
sha256sum -c SHA256SUMS.txt
```

## 3. On-Device Verification Before Marking Latest Release
Test on a real Android phone (Android 10–15) before promoting the release:
- [ ] Microphone (`RECORD_AUDIO`) and notification (`POST_NOTIFICATIONS`) permissions granted cleanly
- [ ] Offline “Dalal” wake-word detected inside normal sentences with Airplane Mode ON
- [ ] Persistent `ACTIVE` conversation continues across multiple turns without repeating “Dalal”
- [ ] “So jao” puts Cutiee to sleep and dismisses the transparent cat overlay
- [ ] Floating overlay shows **only** the transparent animated cat with no card/background/text
- [ ] Dragging works smoothly over other apps (`SYSTEM_ALERT_WINDOW` granted)
- [ ] Voice Settings lists installed Hindi voices, plays previews, and persists pitch/speed across restarts
- [ ] Calls/SMS/alarms prompt for confirmation first; UPI/banking/payment commands are strictly blocked
- [ ] Battery optimization exemption allows uninterrupted background wake-word listening

## 4. Tag & Publish
```bash
git tag -a v2.0.0 -m "SAWAN – CUTIEE v2.0.0"
git push origin v2.0.0
```
