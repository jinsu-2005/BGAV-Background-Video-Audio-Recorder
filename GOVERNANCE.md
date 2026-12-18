# Project Governance — BGAV: Background Video Recorder (`BGAV Rec`)

BGAV operates under a transparent **Creator-Led / BDFL (Benevolent Dictator For Life)** open-source governance model so community contributions can flourish rapidly while preserving the app's strict offline privacy, architecture, and brand integrity.

---

## 1. Roles & Responsibilities

### Original Creator & Lead Maintainer (BDFL)
- **Jinsu (`@jinsu-2005`)** — Original Creator, Copyright Holder, and Lead Maintainer.
- Holds final authority over:
  - Product roadmap, architecture invariants, and UI/UX direction.
  - Approval and merge of all Pull Requests into `main` (enforced via `.github/CODEOWNERS`).
  - Official release tagging, cryptographic APK/AAB release signing, and official distribution on **Google Play Store**, **F-Droid**, and **GitHub Releases**.
  - Brand & trademark enforcement ([TRADEMARK.md](TRADEMARK.md)) and licensing stewardship ([LICENSE](LICENSE), [NOTICE](NOTICE)).

### Trusted Reviewers & Collaborators
- Active contributors who demonstrate consistent engineering rigor, respect for BGAV's offline-first architecture, and helpful code reviews may be invited by **Jinsu (`@jinsu-2005`)** to triage issues, review PRs, and test hardware compatibility across Android OEMs (Motorola, Samsung, Pixel, Xiaomi, OnePlus).

### Community Contributors
- Anyone who submits bug reports, hardware telemetry, translations, documentation improvements, unit tests, or Pull Requests. Every merged contributor is permanently credited in Git history, GitHub Contributors, and [AUTHORS.md](AUTHORS.md).

---

## 2. Non-Negotiable Architecture Pillars

No Pull Request will be merged if it violates any of the following pillars:
1. **Zero Network Permissions**: `INTERNET` and `ACCESS_NETWORK_STATE` remain permanently stripped (`tools:node="remove"`), enforced by automated CI on every PR.
2. **Transparent Foreground Recording**: BGAV always displays clear Android recording notifications and respects OS camera/mic privacy indicators and foreground-service policies.
3. **Crash-Resilient Offline Storage**: 2-second Media3 `FragmentedMp4Muxer` streaming with ISO-BMFF `Mp4OrientationData` rotation metadata directly into date-organized folders.
4. **Adaptive Material You UX & Low RAM**: Dynamic Light/Dark theming, smooth 120Hz ergonomics, and lazy resource allocation.
5. **Preserved Creator Attribution**: All legal notices (`LICENSE`, `NOTICE`, `AUTHORS.md`, SPDX headers, and the in-app About legal notice) remain intact.

---

## 3. Decision & Release Process

1. Proposals for major features or architectural changes begin as a GitHub Issue or Discussion.
2. Pull Requests must pass all automated CI gates (unit tests, `foss` & `playstore` flavor builds, zero-internet manifest check, and creator attribution check) and receive sign-off from `@jinsu-2005`.
3. Releases strictly follow two-part `MAJOR.MINOR` versioning (`gradle/libs.versions.toml`) with monotonically increasing `versionCode`.
