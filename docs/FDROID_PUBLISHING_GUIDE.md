# Publishing & Maintaining BGAV Rec on GitHub, F-Droid & Google Play

## 1. Release Channel Differences (`github` vs `fdroid` vs `playstore`)

| Aspect | **GitHub Release (`github`)** | **Main `f-droid.org` (`fdroid`)** | **Google Play (`playstore`)** |
| :--- | :--- | :--- | :--- |
| **Who Compiles & Signs** | Built & signed by `@jinsu-2005` / GitHub Actions | Compiled from source tags on F-Droid servers | Built as `.aab`, signed via Play App Signing |
| **How Users Get Updates** | GitHub Releases (or Obtainium) | Main F-Droid catalog (once eligible) | Google Play Store |
| **Storage Access** | Direct `/storage/emulated/0/BGAV Recorder/` + SAF custom folder | Direct `/storage/emulated/0/BGAV Recorder/` + SAF custom folder | Zero-permission `Documents / BGAV Recorder/` + SAF custom folder |
| **Network Permissions** | **Zero** (`INTERNET` stripped) | **Zero** (`INTERNET` stripped) | **Zero** (`INTERNET` stripped) |

---

## 2. Main `f-droid.org` & IzzyOnDroid Status

- **Main `f-droid.org` (`fdroid/fdroiddata` MR `!62925`)**: Main F-Droid's Inclusion Policy requires new apps to have **at least 6 months of active public maintenance** (or an established user base). Once BGAV Rec meets that requirement, re-submit `docs/fdroid/io.github.jinsu2005.bgav.yml` using `fdroiddata`'s exact unaltered `Default.md` MR template (with full 40-char commit SHA, embedded screenshots, narrow category, and Reproducible Builds `Binaries:` pointing to the signed GitHub Release APK).
- **IzzyOnDroid Partner Repo**: Optional public F-Droid catalog submission via `https://codeberg.org/IzzyOnDroid/repodata/issues` (indexes signed GitHub Releases APKs under 30 MB with Fastlane metadata).
