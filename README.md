# Jarvis (Phase 1 spike)

Personal Android assistant. This repo currently contains the **Phase 1 foundation spike**:
a Kotlin + Compose + Hilt app with a microphone foreground service that runs a local
wake-word engine and logs detections, so locked-screen / Samsung battery behaviour can be
validated on the Galaxy A57 before building further.

## Requirements
- Android Studio (latest stable). Use its bundled JDK (17 or 21) as the Gradle JDK. System JDK 26 is too new for AGP.
- Android SDK Platform 36 (Android Studio will offer to install it).
- Version numbers in `gradle/libs.versions.toml` may be behind; accept Android Studio's upgrade suggestions if prompted.

## Run
1. Open this folder in Android Studio and let Gradle sync (it will create the Gradle wrapper jar if needed).
2. Enable Developer options + USB debugging on the phone, then Run.
3. Tap **ARM LISTENER**, grant the microphone and notification permissions, and tap **BATTERY**.
4. Engine should read `sherpa-onnx KWS`. Say **Hey Jarvis** (or **Hi Jarvis**). A clap no longer counts as a wake.

The sherpa-onnx AAR (`app/libs/`) and `.onnx` weights are gitignored. Re-download them from sherpa-onnx v2.0.2 and the `kws-models` release if you clone on another machine. Tune `keywordsScore` / `keywordsThreshold` in `SherpaKwsEngine.kt` if false accepts or misses are high.

The engine sits behind the `WakeWordEngine` interface, so openWakeWord (it ships a pretrained "hey_jarvis" model) can be added and benchmarked alongside it.

## Phase 1 test checklist (on the A57)
- [ ] Listening continues with another app in the foreground.
- [ ] Screen off for 10+ minutes: the event log keeps a `alive, peak rms=...` heartbeat every 30 s.
- [ ] No `WARNING: microphone returning pure silence` in the log while the screen is off.
- [ ] Detection works with the screen locked.
- [ ] Service survives after the phone sits idle for 1 hour (check Samsung battery settings if not).
- [ ] False accepts per hour (leave it running during normal use).
- [ ] Battery drain per hour.
- [ ] Which Android and One UI version the A57 runs.

## Layout
- `service/ListeningService.kt`: microphone foreground service and audio loop.
- `wakeword/`: `WakeWordEngine` interface, debug engine, factory. `src/sherpa/` holds the sherpa-onnx engine, compiled only when the AAR is present.
- `core/JarvisStatus.kt`: shared state and event log for the UI.
- `MainActivity.kt`: Compose test screen.
