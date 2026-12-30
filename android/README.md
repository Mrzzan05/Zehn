# Zehn Android Client (v2.0.0)

Native Kotlin + Jetpack Compose + Material 3 Persian-first RTL client for **Zehn Personal Reality Management System**.

## Architectural Contract

- **Zero domain logic on-device:** Reality Engine (`reality/`) owns truth, persistence, curation audit logs, and Semantic Firewalls.
- **Strictly a consumer over HTTP:** Talks to `web/app.py` (`v0.7.0`, `create_runtime()`, read-only `reality/projections.py`, `reality/curation.py`, and isolated `voice/` STT).
- **Voice-First + Offline-Resilient UX:**
  - Pluggable STT (`Android/Samsung SpeechRecognizer`, `faster-whisper`, `Gemini Audio`, `Auto`) with live RMS waveform & editable preview.
  - Obsidian-style live damped spring Mind-Graph with zero-jump pinch/pan and neighbor-pulling drag.
  - Non-blocking backgroundable `%` progress bar (`POST /api/ingest/async` + `GET /api/jobs/{id}`) + persistent local offline outbox (`PendingOutboxStore`).
  - User-approved Manual Entity Merge (with bit-for-bit Undo) and Non-Destructive Assertion Retraction.

## Build Signed Release APK (Windows PowerShell)

Create an untracked `android/keystore.properties` (or pass `ZEHN_KEYSTORE_PATH`, `ZEHN_KEYSTORE_PASSWORD`, `ZEHN_KEY_ALIAS`, `ZEHN_KEY_PASSWORD` env vars):

```properties
storeFile=keystore/zehn-release.jks
storePassword=<your-store-password>
keyAlias=zehn-release
keyPassword=<your-key-password>
```

Then run Release unit tests & build the R8-optimized, non-debuggable Release APK:

```powershell
cd android
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
.\gradlew.bat testReleaseUnitTest assembleRelease --no-daemon
```

Release APK output:
`android\app\build\outputs\apk\release\app-release.apk`

## Run on Samsung Galaxy S24 Ultra (USB Debugging — Recommended)

1. Start Ollama (`gemma3:4b`) and the Zehn server on your laptop (or run via Docker — see `docs/deployment/docker.md`):
   ```powershell
   py -3.14 -m uvicorn web.app:app --host 0.0.0.0 --port 8000
   ```
2. Forward port `8000` over USB and install the signed Release APK (if replacing an older Debug build, uninstall the Debug app once first due to different signing keys):
   ```powershell
   & "E:\Android\Sdk\platform-tools\adb.exe" reverse tcp:8000 tcp:8000
   & "E:\Android\Sdk\platform-tools\adb.exe" install -r android\app\build\outputs\apk\release\app-release.apk
   ```
3. Launch **Zehn** on the phone. Default server URL is `http://127.0.0.1:8000` (works automatically over `adb reverse`). For Wi-Fi LAN / Docker server mode, open Settings in the app and set `http://<server-ip>:8000`.
