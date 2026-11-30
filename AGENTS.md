# Project Engineering Rules — BGAV: Background Video Recorder (`BGAV Rec`)

## Non-Negotiable Architecture & Privacy Invariants
1. **Zero Network Access**: Never add `INTERNET` or `ACCESS_NETWORK_STATE`. Always keep `tools:node="remove"` on both permissions in `app/src/main/AndroidManifest.xml` and verify the merged manifest passes Gate 2 in `scripts/moto-qa-workflow.ps1`. External links in About (GitHub Issues/Releases) must use `Intent.ACTION_VIEW` via the user's browser only.
2. **Transparent Foreground Capture**: Always show clear persistent Android recording notifications and respect OS mic/camera privacy indicators and Android 14–17 foreground service rules. Never add hidden/covert recording bypasses.
3. **Crash-Resilient Direct Date-Folder Storage**: Preserve 2-second Media3 `FragmentedMp4Muxer` streaming (with `Mp4OrientationData`) directly to standard playable files under `<BaseFolder>/<YYYY-MM-DD>/Audio/*.m4a` and `<BaseFolder>/<YYYY-MM-DD>/Video/*.mp4` (universal default `Internal storage / BGAV Recorder` with optional SAF custom folder picker and 300 MB safe reserve).

## Gradle Versioning Rules (`app/build.gradle.kts` & `gradle/libs.versions.toml`)
- `versionName` must strictly follow two-part `"MAJOR.MINOR"` format (`"1.0"`, `"1.1"`, `"2.0"`) centralized in `gradle/libs.versions.toml` (`appVersionName`).
- `versionCode` resolves automatically from `BUILD_NUMBER` / `GITHUB_RUN_NUMBER` → `git rev-list --count HEAD` → `minVersionCodeFloor` (`>= 1`). Never decrease or reuse a released `versionCode`.
- Bump policy:
  - Internal/QA build: keep `versionName`, increment `versionCode` (`+1` or commit).
  - Minor update / bugfix / feature: bump `MINOR` (`1.0` → `1.1`).
  - Major update / breaking redesign: bump `MAJOR` & reset `MINOR` to `0` (`1.4` → `2.0`).

## UI & UX Standards (Moto G57 Power 20:9 Ergonomics)
1. **Adaptive Material You Theme Only**: Every screen must use `MaterialTheme.colorScheme.*` and `AppTheme.semanticColors.*`. Never hardcode dark-only background or text hex values so `System`, `Light`, `Dark`, and Material You Dynamic Wallpaper Color all work seamlessly.
2. **Zero UI Clutter or Clipped Text**: Keep labels crisp and clean (no Vault/FIR/Notes/Offline-badge clutter). Never stuff multi-word sentences inside `FilterChip`s. Use radio-button rows for multi-word quality presets and distinct `CameraRear` / `CameraFront` icons with 3D flip animation.
3. **120Hz Tactile Ergonomics & Low RAM**: Maintain `>= 48dp` minimum touch targets, `HorizontalPager` swipe navigation, `Modifier.tactileClick` spring feedback, lazy `ExoPlayer` allocation only while playing, and allocation-free waveform rendering.
4. **Accessible Automation Hooks**: Provide clear `contentDescription` semantics on non-text buttons (`"Start recording"`, `"Stop recording"`, `"Switch camera"`, `"Hide preview"`).

## Continuous Verification Gate
- After every UI, theme, or recording change, run `powershell -ExecutionPolicy Bypass -File .\scripts\moto-qa-workflow.ps1` against the connected Moto G57 Power (`ZN52247GPD`) and visually inspect all captured screenshots in `qa-reports/latest/`.
