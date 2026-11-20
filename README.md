# Jarvis

Private Android assistant for a Galaxy A54 / A57. Local wake word **Hey Jarvis** / **Hi Jarvis**, then voice Q&A (OpenAI) and device actions such as opening apps. Microphone audio stays on the phone until a command is spoken. Do not commit API keys.

## Requirements

- Windows, PowerShell, USB debugging enabled on the phone
- JDK 17 or 21 (Android Studio JBR). System JDK 26 is too new for this Android Gradle Plugin
- Android SDK Platform 36 and `platform-tools` (`adb`)
- `secrets.properties` in the repo root (gitignored). Copy `secrets.properties.example` and set `OPENAI_API_KEY`

The sherpa-onnx AAR (`app/libs/`) and `.onnx` weights are gitignored. Re-download them from sherpa-onnx v2.0.2 and the `kws-models` release if you clone on another machine.

## Rebuild and install (PowerShell)

Run these from the repo root. `JAVA_HOME` must be JDK 17 or 21 (Android Studio's bundled JBR is fine). `adb` comes from the Android SDK `platform-tools` folder.

### 1. Point Gradle at JDK 17 or 21

```powershell
$env:JAVA_HOME = "C:\Path\To\jbr-21"
```

### 2. Build the debug APK

```powershell
.\gradlew.bat assembleDebug --offline
```

Drop `--offline` the first time, or whenever Gradle needs to download plugins.

The APK is written to `app\build\outputs\apk\debug\app-debug.apk`.

### 3. Install on the phone

Phone unlocked, USB debugging on, one device connected:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

If the SDK is not under `%LOCALAPPDATA%\Android\Sdk`, set `$adb` to that `platform-tools\adb.exe`. `install -r` replaces the existing debug build and keeps app data.

### 4. Confirm the device

```powershell
& $adb devices
```

You should see the phone serial as `device`, not `unauthorized`.

## First run on the phone

1. Open **Jarvis**. Listening does not start by itself. Tap **ARM LISTENER** and allow microphone and notifications. Jarvis then sends itself to the background.
2. Open the app again if you need the screen. Status should read **LISTENING**. Engine should read `sherpa-onnx KWS`.
3. Tap **ACCESS** and enable the Jarvis accessibility service (needed to open apps from the background).
4. Tap **BATTERY**, open **Battery**, and set Jarvis to **Unrestricted**. Turn off **Remove permissions if app is unused**.
5. Say **Hey Jarvis**, wait for the acknowledgement, then give a command (for example **open Chrome**).
6. **STOP** or the spoken command **sleep** turns the mic off. Opening the app again does not restart it; tap **ARM LISTENER**.

## Commands it handles on-device

- Time / date (`what time is it`, `anong oras`)
- Open an app (`open Chrome`, `buksan mo ang google chrome`)
- Home / back
- Cancel (`never mind`, `wag na`)
- Sleep (`sleep`, `stop listening`, `tulog ka`)

Other questions go to OpenAI. Jarvis will not type a lock-screen PIN.

## Android Studio

Open this folder, set the Gradle JDK to 17 or 21, sync, then Run on the connected phone. That is the same debug APK as `assembleDebug`.

## Layout

- `service/ListeningService.kt` — microphone foreground service and audio loop
- `wakeword/` — `WakeWordEngine` interface and factory; `src/sherpa/` is the sherpa-onnx engine
- `agent/` — turn runner and device actions
- `apps/` — launch installed apps by spoken name
- `access/` — accessibility service for background app starts and gestures
- `ai/` — OpenAI provider and local commands
- `MainActivity.kt` — home screen
