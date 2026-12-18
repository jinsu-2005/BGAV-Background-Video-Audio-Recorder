# BGAV: Background Video Recorder (`BGAV Rec`)

> **Offline background audio & video recorder. Screen-off, smart voice, zero ads.**

A fast, 100% offline, Free & Open Source (`GPL-3.0-or-later`) native Kotlin + Jetpack Compose Android Audio & Video Recorder (`minSdk 29`, `compileSdk 36`, `targetSdk 36` — verified on **Motorola Moto G57 Power, Android 17 / API 37, Qualcomm SM6435**).

- **Launcher / Dock Name**: `BGAV Rec`
- **Full Title**: `BGAV: Background Video Recorder`
- **Package ID**: `io.github.jinsu2005.bgav`
- **Original Creator**: **Jinsu** (`@jinsu-2005`)
- **Repository**: [github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder](https://github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder)

## Key Features
- **Zero Internet Permission**: `INTERNET` and `ACCESS_NETWORK_STATE` are stripped at manifest merge (`tools:node="remove"`) across both `foss` (F-Droid) and `playstore` (Google Play) flavors.
- **Universal Default + Custom Save Path**: Saves crash-resilient 2-second Media3 `FragmentedMp4Muxer` recordings directly to:
  ```text
  Internal storage / BGAV Recorder / <YYYY-MM-DD> / Audio / AUD_HH-mm-ss.m4a
  Internal storage / BGAV Recorder / <YYYY-MM-DD> / Video / VID_HH-mm-ss_<quality>.mp4
  ```
  Users can pick any custom folder via Settings (`OpenDocumentTree`) and reset to the universal default in one tap.
- **Upright Video Playback & Frame Thumbnails**: Stamps ISO-BMFF `Mp4OrientationData` using live device tilt hysteresis for both Rear and Front Camera2 sensors, paired with a bounded `12 MB` `LruCache` video frame preview gallery and edge-to-edge fullscreen player.
- **High-Visibility Video Recording (Preview On & Preview Off)**: Live Camera2 viewfinder with crimson tally framing brackets & live audio VU meter, or 1-tap **Preview Off** stealth card that keeps hardware HEVC/H.264 recording active in background or screen-off.
- **Symmetric Controls & Expanded Qualities**:
  - Left-side quality selector for **both Audio & Video**, center 120Hz dual-ring shutter, and right-side 3D 180° Rear/Front flip (`CameraRear` / `CameraFront`).
  - **6 Video Presets**: `480p 8fps`, `720p 8fps`, `720p 30fps`, `1080p 30fps`, `1080p 60fps`, `4K 30fps` (`HEVC / H.265` or `H.264 / AVC`).
  - **4 Audio Presets**: `24 kbps` Voice Saver, `48 kbps` Standard, `96 kbps` High Clarity, `160 kbps` Studio HD Stereo.
- **Floating Background Widget & Colorized Chronometer Notification**: Auto-dimming overlay widget (`44–76 dp`) with live timer pill + zero-CPU native Android chronometer notification with `Stop`, `Flip Camera`, and `Audio Only` / `Switch to Video` shade actions.
- **Guided First-Install Permissions Center**: Interactive onboarding & recovery UI with direct deep-links into Android system Settings whenever runtime dialogs are suppressed.

## Dual Store Build Flavors (F-Droid & Google Play Store)

| Flavor | Target Store | Storage Behavior | Build Command |
| :--- | :--- | :--- | :--- |
| **`foss`** | **F-Droid & GitHub Releases** | Direct `/storage/emulated/0/BGAV Recorder/` (`MANAGE_EXTERNAL_STORAGE`) + SAF custom picker | `.\gradlew.bat assembleFossRelease` |
| **`playstore`** | **Google Play Store** | Zero-permission `Documents / BGAV Recorder/` + SAF custom picker (strips `MANAGE_EXTERNAL_STORAGE`) | `.\gradlew.bat bundlePlaystoreRelease` |

### Local Build, Unit Tests & Moto G57 Power Continuous QA
```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-22"

# Print resolved MAJOR.MINOR versionName and monotonic versionCode
.\gradlew.bat :app:printVersionInfo

# Test & build both F-Droid (foss) and Google Play (playstore) debug APKs
.\gradlew.bat testFossDebugUnitTest testPlaystoreDebugUnitTest assembleFossDebug assemblePlaystoreDebug

# Run full 6-gate build + dual-manifest audit + live Moto G57 Power QA suite
powershell -ExecutionPolicy Bypass -File .\scripts\moto-qa-workflow.ps1
```

## License, Creator Attribution, Trademark & Contributing

- **License**: Copyright © 2025–2026 **Jinsu (`@jinsu-2005`)**. Licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)** — see [LICENSE](LICENSE).
- **Mandatory Attribution ([NOTICE](NOTICE))**: Under **GNU GPLv3 Sections 5(d) & 7(b)**, all forks, clones, and modified distributions must remain free & open-source and preserve Original Creator attribution to **Jinsu (`@jinsu-2005`)** in source headers, `NOTICE`, `AUTHORS.md`, and the interactive in-app About legal screen.
- **Trademark Policy ([TRADEMARK.md](TRADEMARK.md))**: Under **GPLv3 Section 7(e)**, `BGAV`, `BGAV Rec`, `BGAV: Background Video Recorder`, `io.github.jinsu2005.bgav`, and the studio adaptive icon are reserved by **Jinsu (`@jinsu-2005`)**. Official unmodified **F-Droid** builds are expressly authorized (`docs/fdroid/io.github.jinsu2005.bgav.yml`); modified third-party forks must rebrand while preserving creator credit.
- **Contributing & Governance**: Community contributions are warmly welcomed! See [CONTRIBUTING.md](CONTRIBUTING.md) (including the Inbound CLA), [GOVERNANCE.md](GOVERNANCE.md), [AUTHORS.md](AUTHORS.md), and [SECURITY.md](SECURITY.md).
