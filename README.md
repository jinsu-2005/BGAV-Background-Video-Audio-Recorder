# BGAV: Background Video Recorder (`BGAV Rec`)

> **Offline background audio & video recorder. Screen-off, smart voice, zero ads.**

A fast, 100% offline native Kotlin + Jetpack Compose Android Audio & Video Recorder (`minSdk 29`, `compileSdk 36`, `targetSdk 36` — verified on **Motorola Moto G57 Power, Android 17 / API 37, Qualcomm SM6435**).

- **Launcher / Dock Name**: `BGAV Rec`
- **Full Title**: `BGAV: Background Video Recorder`
- **Repository**: [github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder](https://github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder)

## Key Features
- **Zero Internet Permission**: `INTERNET` and `ACCESS_NETWORK_STATE` are stripped at manifest merge (`tools:node="remove"`).
- **Universal Default + Custom Save Path**: Saves crash-resilient 2-second Media3 `FragmentedMp4Muxer` recordings directly to:
  ```text
  Internal storage / BGAV Recorder / <YYYY-MM-DD> / Audio / AUD_HH-mm-ss.m4a
  Internal storage / BGAV Recorder / <YYYY-MM-DD> / Video / VID_HH-mm-ss_<quality>.mp4
  ```
  Users can pick any custom folder via Settings (`OpenDocumentTree`) and reset to the universal default in one tap.
- **Upright Video Playback & Frame Thumbnails**: Stamps ISO-BMFF `Mp4OrientationData` using live device tilt hysteresis for both Rear and Front Camera2 sensors, paired with a bounded `12 MB` `LruCache` video frame preview gallery and edge-to-edge fullscreen player.
