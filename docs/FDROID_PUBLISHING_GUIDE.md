# Publishing & Maintaining BGAV Rec on F-Droid, GitHub & Google Play

## 1. Live Official Self-Hosted F-Droid Repository (Active Now)

BGAV Rec publishes an **official, cryptographically signed F-Droid repository** directly on GitHub Pages via `.github/workflows/pages.yml` (`fdroidserver` generating signed `index-v2.json`, `entry.jar`, and `index-v1.jar` on every release):

- **Repo URL**: `https://jinsu-2005.github.io/BGAV-Background-Video-Audio-Recorder/fdroid/repo`
- **SHA-256 Signing Fingerprint**: `E628C4EF5099156550A1E184333ECDF1F1FDB83DB9EA1F3B7A8C4E8EFBD31AEC`
- **1-Tap Client Deep Link**: `fdroidrepos://jinsu-2005.github.io/BGAV-Background-Video-Audio-Recorder/fdroid/repo?fingerprint=E628C4EF5099156550A1E184333ECDF1F1FDB83DB9EA1F3B7A8C4E8EFBD31AEC`
- **Supported Clients**: Official F-Droid app, Droid-ify, Neo Store.
- **Auto-Updates**: Triggered automatically on every published GitHub Release (`v2.0`, `v2.1`, ...), pulling up to the latest 3 signed `BGAV-Rec-*-github.apk` releases plus Fastlane icons, descriptions, changelogs, and screenshots.

---

## 2. Release Channel Differences (`github` vs `fdroid` vs `playstore`)

| Aspect | **GitHub + Official F-Droid Repo (`github`)** | **Main `f-droid.org` (`fdroid`)** | **Google Play (`playstore`)** |
| :--- | :--- | :--- | :--- |
| **Who Compiles & Signs** | Built & signed by `@jinsu-2005` / GitHub Actions | Compiled from source tags on F-Droid servers | Built as `.aab`, signed via Play App Signing |
| **How Users Get Updates** | Official BGAV F-Droid Repo, GitHub Releases, or Obtainium | Main F-Droid catalog (once eligible) | Google Play Store |
| **Storage Access** | Direct `/storage/emulated/0/BGAV Recorder/` + SAF custom folder | Direct `/storage/emulated/0/BGAV Recorder/` + SAF custom folder | Zero-permission `Documents / BGAV Recorder/` + SAF custom folder |
| **Network Permissions** | **Zero** (`INTERNET` stripped) | **Zero** (`INTERNET` stripped) | **Zero** (`INTERNET` stripped) |

---

## 3. Main `f-droid.org` & IzzyOnDroid Status

- **Main `f-droid.org` (`fdroid/fdroiddata` MR `!62925`)**: Main F-Droid's Inclusion Policy requires new apps to have **at least 6 months of active public maintenance** (or an established user base). Once BGAV Rec meets the 6-month public track record, re-submit `docs/fdroid/io.github.jinsu2005.bgav.yml` using `fdroiddata`'s exact unaltered `Default.md` MR template (with full 40-char commit SHA, embedded screenshots, narrow category, and Reproducible Builds `Binaries:` pointing to the signed GitHub Release APK).
- **IzzyOnDroid Partner Repo**: Optional additional F-Droid catalog submission via `https://codeberg.org/IzzyOnDroid/repodata/issues` (indexes signed GitHub Releases APKs under 30 MB with Fastlane metadata).
