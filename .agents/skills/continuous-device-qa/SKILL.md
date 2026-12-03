---
name: continuous-device-qa
description: >-
  Run the end-to-end version check, unit tests, APK build, zero-internet manifest audit,
  Moto G57 Power (Android 17) hardware deployment, live audio/video preview & direct-folder
  storage verification, cold-launch/RAM telemetry, logcat crash audit, and visual screenshot
  review loop. Use whenever modifying UI, themes, navigation, recording pipelines, or build versioning.
---

# Continuous Improvement & Real-Device QA Workflow — BGAV: Background Video Recorder

Use this workflow after any code, UI, theme, versioning, or recording change to guarantee zero regressions on the Moto G57 Power (`ZN52247GPD`, Android 17 / Qualcomm SM6435).

## Continuous Improvement Loop

1. **Implement Change**: Keep UI bound to `MaterialTheme.colorScheme` + `AppTheme.semanticColors`, keep cold startup lazy, and keep `contentDescription` labels intact.
2. **Run Automated Hardware QA Pipeline**:
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\moto-qa-workflow.ps1
   ```
   Enforces 6 automated gates:
   - **Gate 0**: `.\gradlew.bat printVersionInfo` validates two-part `MAJOR.MINOR` `versionName` and positive `versionCode`.
   - **Gate 1**: JVM unit tests (`testDebugUnitTest`) + debug APK build (`assembleDebug`).
   - **Gate 2**: Zero-`INTERNET` / zero-`ACCESS_NETWORK_STATE` merged manifest assertion.
   - **Gate 3**: Real Moto G57 Power (`ZN52247GPD`) telemetry + cold launch speed (`TotalTime` ms) + RAM (`TOTAL PSS`).
   - **Gate 4**: Install APK, grant permissions + root folder access, test live Audio capture, test Video mode with live in-app camera preview + 3D Rear/Front flip + Hide Preview + recording + mode persistence (`Video -> Stop -> Record`), verify real `.m4a` and `.mp4` files exist inside `/sdcard/BGAV Recorder/<YYYY-MM-DD>/Audio` and `Video`, and capture screenshots of all 3 dock tabs (`Record`, `Files`, `Settings` + bottom `About & Updates`) to `qa-reports/latest/`.
   - **Gate 5**: `logcat` audit for fatal exceptions, ANRs, `CodecException`, `CameraAccessException`, and `ForegroundServiceStartNotAllowedException`.
3. **Mandatory Visual Inspection**:
   - Inspect all generated screenshots in `qa-reports/latest/` via `read_file` to verify zero clipped text, distinct Rear/Front camera icons, live camera preview, video thumbnails in Recordings, dropdown Settings controls, and bottom About/Updates section.
4. **Never Kill Persistent ADB Server**:
   - Never run `adb kill-server`; always target `-s ZN52247GPD`.
