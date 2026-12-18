# Contributing to BGAV: Background Video Recorder (`BGAV Rec`)

Thank you for helping make **BGAV: Background Video Recorder** the cleanest, fastest, 100% offline background audio & video recorder on Android! Every merged contributor is permanently credited in Git history, GitHub Contributors, and [AUTHORS.md](AUTHORS.md).

---

## 1. Quick Start & Local Verification

### Prerequisites
- **JDK 17–22** (Android compile target is Java 17 / Kotlin 2.2)
- **Android SDK** (`compileSdk 36`, `minSdk 29`)

### Build & Test Both Store Flavors
```powershell
# Verify MAJOR.MINOR versionName and monotonic versionCode
.\gradlew.bat :app:printVersionInfo

# Run all unit tests & assemble both F-Droid (foss) and Google Play (playstore) APKs
.\gradlew.bat testFossDebugUnitTest testPlaystoreDebugUnitTest assembleFossDebug assemblePlaystoreDebug
```

### Continuous Real-Device QA (Optional)
If you have a physical Android device connected over ADB, run the 6-gate QA harness:
```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\moto-qa-workflow.ps1
```

---

## 2. Mandatory Architecture & Privacy Rules

Before opening a Pull Request, verify your changes uphold every invariant:
- **Zero Network Access**: Never add `INTERNET` or `ACCESS_NETWORK_STATE` permissions or any library requiring internet/analytics/telemetry.
- **Play Store vs F-Droid Flavor Separation**:
  - `foss` flavor (F-Droid & GitHub Releases) includes `MANAGE_EXTERNAL_STORAGE` for direct `/storage/emulated/0/BGAV Recorder/`.
  - `playstore` flavor (Google Play Store) strips `MANAGE_EXTERNAL_STORAGE` and uses `Documents/BGAV Recorder` + SAF `OpenDocumentTree` custom folder picking. Gate any All-Files-Access UI with `BuildConfig.ALLOW_ALL_FILES_ACCESS`.
- **Adaptive Material You Theme Only**: Use `MaterialTheme.colorScheme.*` and `AppTheme.semanticColors.*` — never hardcode dark-only backgrounds or text colors.
- **SPDX Header on New Files**: Include the standard copyright header at the top of every new Kotlin file:
  ```kotlin
  /*
   * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
   * Copyright (C) <Year> <Your Name> (@your-handle)
   * SPDX-License-Identifier: GPL-3.0-or-later
   */
  ```
- **Preserve Creator Attribution**: Never remove or modify the Original Creator copyright notices in `NOTICE`, `AUTHORS.md`, `AppBranding.kt`, or the in-app About legal section.

---

## 3. Contributor License Agreement (Inbound CLA) & Developer Certificate of Origin

To protect the long-term sustainability, legal clarity, and store distribution (Google Play Store & F-Droid) of **BGAV: Background Video Recorder**, all contributions submitted via Pull Request or patch are governed by the following **Individual Contributor License Agreement (CLA)**:

1. **You Keep Copyright to Your Work**: You retain full ownership of the copyright to your original contributions and receive public credit in Git history and [AUTHORS.md](AUTHORS.md).
2. **Grant of Rights to the Original Creator & Project Steward (`Jinsu / @jinsu-2005`)**: By submitting a Pull Request and checking the CLA confirmation box in the PR template, you hereby grant **Jinsu (`@jinsu-2005`)** — as Original Creator and Lead Maintainer of BGAV — a perpetual, worldwide, non-exclusive, no-charge, royalty-free, irrevocable copyright and patent license to reproduce, prepare derivative works of, publicly display, publicly perform, sublicense, distribute, and re-license your Contribution as part of official BGAV releases (under `GPL-3.0-or-later` and any future official distribution terms).
3. **Originality (DCO)**: You represent that your Contribution is your original creation (or you have the legal right to submit it under these terms) and does not introduce proprietary or incompatible third-party code.

---

## 4. Submitting a Pull Request

1. Fork `https://github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder` and create a descriptive feature or bugfix branch (`fix/camera-focus-lock` or `feat/tile-quick-toggle`).
2. Keep commits clean, focused, and conventional (`feat(...)`, `fix(...)`, `perf(...)`, `ui(...)`, `test(...)`).
3. Ensure `./gradlew :app:printVersionInfo testFossDebugUnitTest testPlaystoreDebugUnitTest assembleFossDebug assemblePlaystoreDebug` passes locally.
4. Open a Pull Request filling out `.github/PULL_REQUEST_TEMPLATE.md` and confirming the CLA checkbox. `@jinsu-2005` will review and provide feedback!
