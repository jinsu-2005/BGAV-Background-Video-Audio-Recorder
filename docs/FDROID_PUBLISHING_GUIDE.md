# Publishing & Maintaining BGAV Rec on F-Droid, GitHub & Google Play

## 1. Release Channel Differences (`github` vs `fdroid` vs `playstore`)

| Aspect | **GitHub Release (`github`)** | **F-Droid (`fdroid`)** | **Google Play (`playstore`)** |
| :--- | :--- | :--- | :--- |
| **Who Compiles & Signs** | Built & signed by `@jinsu-2005` / GitHub Actions | Compiled cleanly from source tags on F-Droid servers (signed by F-Droid or Reproducible Build verified) | Built as `.aab`, signed via Play App Signing |
| **How Users Get Updates** | GitHub Releases (or Obtainium) | Automatically via the F-Droid client | Automatically via Google Play Store |
| **About -> Updates Row** | Direct link to GitHub Releases & Changelog | Shows *"App updates managed by F-Droid"* + GitHub Changelog link | Shows *"App updates managed by Google Play"* + GitHub Release Notes link |
| **Storage Access** | Direct `/storage/emulated/0/BGAV Recorder/` (`MANAGE_EXTERNAL_STORAGE`) + SAF custom folder | Direct `/storage/emulated/0/BGAV Recorder/` (`MANAGE_EXTERNAL_STORAGE`) + SAF custom folder | Zero-permission `Documents / BGAV Recorder/` + SAF custom folder (`MANAGE_EXTERNAL_STORAGE` stripped!) |
| **Network Permissions** | **Zero** (`INTERNET` stripped) | **Zero** (`INTERNET` stripped) | **Zero** (`INTERNET` stripped) |

---

## 2. How F-Droid Connects to GitHub & Auto-Updates

F-Droid does **not** copy APKs from GitHub Releases directly:
1. F-Droid's automated `checkupdates` bot polls your GitHub repo (`https://github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder.git`) for new Git tags matching `^v[0-9]+\.[0-9]+$` (e.g. `v2.0`, `v2.1`) and reads exact versions from `gradle/libs.versions.toml` via `UpdateCheckData`.
2. When you push a new tag (after bumping `appVersionName` and `appVersionCode` in `gradle/libs.versions.toml` and adding `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`), F-Droid checks out that tag, compiles `./gradlew assembleFdroidRelease` in a clean Debian VM (with zero proprietary Google blobs and `dependenciesInfo` omitted), and publishes the update automatically to all F-Droid users.
3. Because F-Droid signs with its own key (unless Reproducible Builds `Binaries:` is enabled with your release keystore), users should stay on whichever single store channel they installed from. Run `fdroid lint io.github.jinsu2005.bgav` in your `fdroiddata` fork before opening the MR to verify metadata hygiene.

---

## 3. Step-by-Step First-Time F-Droid Submission

1. **Push `main` and tag `v2.0` to GitHub**:
   ```powershell
   git push -u origin main
   git push origin v2.0
   ```
2. **Fork `fdroiddata` on GitLab**:
   - Visit `https://gitlab.com/fdroid/fdroiddata` and fork the repository.
3. **Add BGAV's metadata recipe**:
   - Copy `docs/fdroid/io.github.jinsu2005.bgav.yml` into `metadata/io.github.jinsu2005.bgav.yml` in your `fdroiddata` fork.
4. **Open a Merge Request (`New App: BGAV: Background Video Recorder`)**:
   - Reference `LICENSE` (`GPL-3.0-or-later`), `TRADEMARK.md` (which explicitly grants F-Droid permission to publish unmodified builds under the BGAV name & logo), and our `fastlane/metadata/android/en-US/` store listing (which F-Droid automatically imports for app description & changelogs!).
5. **Enable GitHub Pages for the Website**:
   - On GitHub -> **Settings -> Pages -> Source**, select **GitHub Actions** so `.github/workflows/pages.yml` publishes `docs/` live to `https://jinsu-2005.github.io/BGAV-Background-Video-Audio-Recorder/`.
