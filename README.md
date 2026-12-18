<div align="center">

# BGAV: Background Video Recorder (`BGAV Rec`)

**Offline background audio & video recorder. Screen-off, smart voice, zero ads.**

[![Version](https://img.shields.io/badge/Version-2.0-2563EB?style=for-the-badge)](https://github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-2DD47C?style=for-the-badge)](LICENSE)
[![Offline](https://img.shields.io/badge/Internet_Permission-ZERO-0F766E?style=for-the-badge)](SECURITY.md)
[![Android 10+](https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://jinsu-2005.github.io/BGAV-Background-Video-Audio-Recorder/)

[🌐 **Official Website**](https://jinsu-2005.github.io/BGAV-Background-Video-Audio-Recorder/) •
[⬇️ **Direct Signed v2.0 APK**](https://github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder/releases/download/v2.0/BGAV-Rec-v2.0-github.apk) •
[📦 **GitHub Releases**](https://github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder/releases/latest) •
[🐛 **Report an Issue**](https://github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder/issues) •
[🤝 **Contribute**](CONTRIBUTING.md)

</div>

---

## Screenshots

### Dark Theme (Default)
<p align="center">
  <img src="docs/assets/screenshots/dark/1-record.png" alt="Dark Mode Audio Recorder" width="16%" />
  <img src="docs/assets/screenshots/dark/2-video.png" alt="Dark Mode Live Video &amp; Zoom" width="16%" />
  <img src="docs/assets/screenshots/dark/3-files.png" alt="Dark Mode Files" width="16%" />
  <img src="docs/assets/screenshots/dark/4-settings.png" alt="Dark Mode Settings" width="16%" />
  <img src="docs/assets/screenshots/dark/5-widget.png" alt="Semicircle Floating Dial" width="16%" />
  <img src="docs/assets/screenshots/dark/6-notification.png" alt="Notification Controls" width="16%" />
</p>

### Light Theme
<p align="center">
  <img src="docs/assets/screenshots/light/1-record.png" alt="Light Mode Audio Recorder" width="16%" />
  <img src="docs/assets/screenshots/light/2-video.png" alt="Light Mode Video Zoom" width="16%" />
  <img src="docs/assets/screenshots/light/3-files.png" alt="Light Mode Files" width="16%" />
  <img src="docs/assets/screenshots/light/4-settings.png" alt="Light Mode Settings" width="16%" />
  <img src="docs/assets/screenshots/light/5-widget.png" alt="Floating Controls on Wallpaper" width="16%" />
  <img src="docs/assets/screenshots/light/6-about.png" alt="About &amp; Device Specs" width="16%" />
</p>

---

## Why BGAV Rec?

**BGAV Rec** is a clean, fast, 100% free Android audio and video recorder built for reliability, privacy, and low battery use:

- **100% Offline Forever** — Has **zero internet permission**. Your recordings stay strictly on your phone.
- **Screen-Off & Background Recording** — Keeps recording smoothly with the preview hidden, in the background, or with the screen off, paired with a calm live notification bar.
- **Crash-Safe Recordings** — Saves playable `.mp4` and `.m4a` clips continuously in 2-second blocks so you never lose a recording if the phone restarts or runs out of battery.
- **Video Zoom & Live Preview Controls** — Pinch-to-zoom or tap quick zoom stops (`1x`, `2x`, `4x`), flip Rear & Front cameras smoothly, or hide the preview with one tap.
- **Small Files, Crisp Quality** — Hardware **H.265 (HEVC)** compression keeps videos sharp while saving ~30% storage and keeping your phone cool, from ultra-light `480p 8fps` up to `4K 30fps` and `24–160 kbps` audio.
- **Smart Date-Organized Folders** — Automatically saves inside `BGAV Recorder / <Date> / Audio & Video`, with an option to pick any custom save folder and reset anytime.
- **Fast Multi-Select File Manager** — Video preview thumbnails, upright fullscreen playback, system date/time formatting, long-press **Select All**, batch share, batch delete, and modern file renaming.
- **Semicircle Floating Dial Widget** — Optional compact `32 dp` app-icon floating overlay (`28–72 dp`) with orientation-aware radial actions, crisp vector icons, sonar pulse, edge-snap, and toggleable live timer (off by default).
- **Flagship Obsidian Dark Mode** — Deep OLED dark theme enabled by default (plus Light, System & Material You Wallpaper options), glassmorphic bottom dock, and proactive low-storage heads-up alerts with automatic 300 MB safe stop.

---

## Download Channels

| Channel | Best For | Build Flavor | Updates |
| :--- | :--- | :--- | :--- |
| **GitHub Releases** | Fastest direct APK download + root `BGAV Recorder` folder | `github` | GitHub Releases / Obtainium |
| **F-Droid** | Verified open-source build compiled from source | `fdroid` | F-Droid Client ([Guide](docs/FDROID_PUBLISHING_GUIDE.md)) |
| **Google Play Store** | Standard Play Store install (`Documents/BGAV Recorder` + custom folder) | `playstore` | Google Play |

---

## Project Folder Structure

```text
BGAV-Background-Video-Audio-Recorder/
├── app/
│   ├── build.gradle.kts              # Version 2.0, 3 store flavors (github, fdroid, playstore)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml   # Hard zero-internet manifest rules
│       │   ├── java/.../
│       │   │   ├── config/           # Branding, exact bitrate calculator & DataStore settings
│       │   │   ├── data/             # Date-folder storage, SAF picker & thumbnail cache
│       │   │   ├── recording/        # Audio, Camera2 video/zoom, Mp4DurationPatcher, widget & service
│       │   │   └── ui/               # Glass dock, Record, Files, Settings, Permissions & About screens
│       │   └── res/                  # Studio adaptive/monochrome icons & launcher search shortcuts
│       ├── playstore/                # Play Store manifest (strips MANAGE_EXTERNAL_STORAGE)
│       └── test/                     # JVM unit tests (duration patcher, orientation, storage, branding)
├── docs/                             # GitHub Pages SEO website + F-Droid submission metadata
├── fastlane/metadata/android/en-US/  # Store descriptions & release changelogs
├── scripts/moto-qa-workflow.ps1      # Automated 6-gate real-device QA & verification script
├── .github/workflows/                # CI privacy audit, automated GitHub Releases & Pages deploy
├── LICENSE                           # GNU General Public License v3.0
├── NOTICE                            # Mandatory Original Creator Attribution (GPLv3 §7b)
├── TRADEMARK.md                      # Brand reservation + official F-Droid build authorization
└── CONTRIBUTING.md                   # Contributor guide & Inbound CLA
```

---

## Building Locally

```powershell
# Verify versionName (2.0) and monotonic versionCode
.\gradlew.bat :app:printVersionInfo

# Run all unit tests & assemble all 3 store channels
.\gradlew.bat testGithubDebugUnitTest testFdroidDebugUnitTest testPlaystoreDebugUnitTest assembleGithubDebug assembleFdroidDebug assemblePlaystoreDebug

# Run automated hardware QA on a connected Android device
powershell -ExecutionPolicy Bypass -File .\scripts\moto-qa-workflow.ps1
```

---

## Creator, License & Contributing

<p>Made with ♥ by <a href="https://github.com/jinsu-2005"><strong>Jinsu J (@jinsu-2005)</strong></a></p>

- **License**: Free & Open Source under **GNU GPL v3.0 or later** ([LICENSE](LICENSE)).
- **Attribution**: All forks and modified versions must stay open-source and preserve Original Creator credit to **Jinsu J (`@jinsu-2005`)** per [NOTICE](NOTICE) and [AUTHORS.md](AUTHORS.md).
- **Trademark**: `BGAV`, `BGAV Rec`, `io.github.jinsu2005.bgav`, and the BGAV lens icon are reserved by **Jinsu J** ([TRADEMARK.md](TRADEMARK.md)), with explicit authorization for official unmodified F-Droid builds.
- **Contribute**: PRs, translations, and device tests are warmly welcome — see [CONTRIBUTING.md](CONTRIBUTING.md) and [GOVERNANCE.md](GOVERNANCE.md).
