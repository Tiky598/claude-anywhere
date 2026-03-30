# Local Android Debugging

This project now includes a repo-local debugging workflow that does not depend on global `java`, `gradle`, or `adb` entries in `PATH`.

## What It Sets Up

- Uses Android Studio's bundled JBR automatically when `JAVA_HOME` is not already set.
- Resolves the Android SDK from `ANDROID_SDK_ROOT`, `ANDROID_HOME`, or `local.properties`.
- Keeps Gradle cache, temp files, and Android prefs inside the repo with `/.gradle-user`, `/.codex-tmp`, and `/.android-home`.
- Restores the Gradle wrapper so builds can run through `gradlew.bat`.
- Writes captured device logs into `artifacts/` so failures can be inspected later.

## Commands

Run all commands from the repo root in PowerShell:

```powershell
.\scripts\android-dev.ps1 doctor
.\scripts\android-dev.ps1 build
.\scripts\android-dev.ps1 install
.\scripts\android-dev.ps1 launch
.\scripts\android-dev.ps1 logcat -ClearLogcat
.\scripts\android-dev.ps1 repro -CrashOnly
```

## Typical Flow

1. Connect a phone with USB debugging enabled, or start an emulator.
2. Run `.\scripts\android-dev.ps1 doctor` to confirm SDK, JDK, Gradle, and device detection.
3. Run `.\scripts\android-dev.ps1 repro` to build, install, launch, clear logcat, and start log capture.
4. Reproduce the bug on the device.
5. Stop log capture with `Ctrl+C`.
6. Inspect the generated log file under `artifacts/repro/` or `artifacts/logcat/`.

## Notes

- `install` rebuilds by default; pass `-SkipBuild` if the APK is already current.
- `logcat` and `repro` support `-CrashOnly` to reduce log noise.
- `build` and `install` accept additional Gradle args with `-GradleArgs`, for example:

```powershell
.\scripts\android-dev.ps1 build -GradleArgs @("--info")
```
