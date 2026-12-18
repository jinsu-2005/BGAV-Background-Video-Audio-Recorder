# Security & Offline Privacy Policy — BGAV: Background Video Recorder

## Hard Offline Guarantee

BGAV is engineered from the ground up with **zero network attack surface**:
- `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are explicitly stripped at manifest merge time (`tools:node="remove"`) across all flavors (`foss` and `playstore`).
- Automated CI (`android-ci.yml`) and local hardware QA (`scripts/moto-qa-workflow.ps1`) fail any build where a network permission leaks into a merged APK manifest.
- Recordings are written directly to local device storage with zero cloud sync, zero analytics, and zero third-party ad SDKs.

## Supported Versions

| Version | Supported |
| :--- | :--- |
| `1.1.x` (Current) | :white_check_mark: Active security & bugfix support |
| `1.0.x` | :x: Upgrade to `1.1` |

## Reporting a Vulnerability

If you discover a security or privacy issue (such as a permission bypass, file exposure, FileProvider misconfiguration, or dependency vulnerability):

1. **Do not open a public GitHub issue** with exploit details.
2. Use **GitHub Private Vulnerability Reporting** (`Security -> Advisories -> Report a vulnerability`) on `jinsu-2005/BGAV-Background-Video-Audio-Recorder`, or email **Jinsu (`@jinsu-2005`)** directly at `jinsu.j2005@gmail.com`.
3. Include steps to reproduce, device model, Android version, and BGAV version (`Settings -> About -> Copy Specs`).

We aim to acknowledge reports within 48 hours and release a verified fix promptly.
