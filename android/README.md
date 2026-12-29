# Zehn Android Client (Phase A)

Thin native Kotlin + Jetpack Compose + Material 3 client for **Zehn Personal Reality Management System**.

## Architectural Contract

- **Zero domain logic on-device:** Reality Engine (`reality/`, frozen at `v1.0-thesis`) owns truth, persistence, and Semantic Firewalls.
- **Strictly a consumer over HTTP:** Talks to `web/app.py` (`create_runtime()` + read-only `reality/projections.py`).
- **Voice-first UX shell:** Ready for Phase B (`Android WAV -> HTTP -> Local Whisper STT -> Reality Engine`).

## Build & Unit Tests (Windows PowerShell)

```powershell
cd android
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
.\gradlew.bat testDebugUnitTest assembleDebug
```

Debug APK output:
`android\app\build\outputs\apk\debug\app-debug.apk`

## Run on Samsung Galaxy S24 Ultra (USB Debugging — Recommended)

1. Start Ollama (`gemma3:4b`) and the Zehn server on your laptop:
   ```powershell
   py -3.14 -m uvicorn web.app:app --host 0.0.0.0 --port 8000
   ```
2. Connect S24 Ultra via USB with **USB Debugging** enabled, forward port `8000`, and install the APK:
   ```powershell
   & "E:\Android\Sdk\platform-tools\adb.exe" reverse tcp:8000 tcp:8000
   & "E:\Android\Sdk\platform-tools\adb.exe" install -r android\app\build\outputs\apk\debug\app-debug.apk
   ```
3. Launch **Zehn** on the phone. Default server URL is `http://127.0.0.1:8000` (works automatically over `adb reverse`). For Wi-Fi LAN mode, open Settings in the app and set `http://<laptop-lan-ip>:8000`.
