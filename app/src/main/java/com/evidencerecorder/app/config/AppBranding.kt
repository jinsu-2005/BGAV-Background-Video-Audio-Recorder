/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.config

data class ChangelogRelease(
    val versionName: String,
    val dateLabel: String,
    val highlights: List<String>
)

/**
 * Single source of truth for BGAV product identity, launcher & search metadata,
 * universal default internal storage folder, developer links, and concise changelog.
 */
object AppBranding {
    const val APP_FULL_NAME = "BGAV: Background Video Recorder"
    const val APP_SHORT_NAME = "BGAV Rec"
    const val APP_DISPLAY_NAME = APP_FULL_NAME

    // Exact 77-character short description for launcher/system search & store metadata
    const val SHORT_DESCRIPTION =
        "Offline background audio & video recorder. Screen-off, smart voice, zero ads."

    const val APP_FOLDER_NAME = "BGAV Recorder"
    const val LEGACY_APP_FOLDER_NAME = "Evidence Recorder"

    const val DEVELOPER_NAME = "Jinsu"
    const val DEVELOPER_HANDLE = "@jinsu-2005"
    const val DEVELOPER_EMAIL = "jinsu.j2005@gmail.com"

    const val GITHUB_PROFILE_URL = "https://github.com/jinsu-2005"
    const val GITHUB_REPO_URL = "https://github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder"
    const val GITHUB_ISSUES_URL = "$GITHUB_REPO_URL/issues"
    const val GITHUB_RELEASES_URL = "$GITHUB_REPO_URL/releases"
    const val GITHUB_LICENSE_URL = "$GITHUB_REPO_URL/blob/main/LICENSE"
    const val GITHUB_CONTRIBUTING_URL = "$GITHUB_REPO_URL/blob/main/CONTRIBUTING.md"
    const val GITHUB_TRADEMARK_URL = "$GITHUB_REPO_URL/blob/main/TRADEMARK.md"

    const val LICENSE_NAME = "GNU GPL v3.0"
    const val LICENSE_SPDX = "GPL-3.0-or-later"
    const val COPYRIGHT_NOTICE = "Copyright © 2025–2026 Jinsu (@jinsu-2005)"
    const val SECTION_7B_ATTRIBUTION_RULE =
        "Under GNU GPLv3 Sections 5(d) & 7(b), all forks and modified versions must remain free & open-source and preserve Original Creator attribution to Jinsu (@jinsu-2005) in source headers, NOTICE, AUTHORS.md, and this About screen."
    const val TRADEMARK_NOTICE =
        "BGAV, BGAV Rec, BGAV: Background Video Recorder, io.github.jinsu2005.bgav, and the BGAV studio lens logo are reserved by Jinsu (@jinsu-2005). Official unmodified F-Droid builds are expressly authorized; third-party modified forks must rebrand."

    const val NOTIFICATION_CHANNEL_RECORDING = "bgav_active_recording_channel"
    const val NOTIFICATION_CHANNEL_ALERTS = "bgav_storage_thermal_alerts_channel"
    const val FOREGROUND_NOTIFICATION_ID = 4101
    const val ALERT_NOTIFICATION_ID = 4102

    val CHANGELOG_RELEASES = listOf(
        ChangelogRelease(
            versionName = "1.1",
            dateLabel = "Dec 2026",
            highlights = listOf(
                "Fixed video playback orientation via Media3 Mp4OrientationData + live device tilt sensor",
                "Fixed Video -> Stop -> Record mode persistence & Camera2 HAL close synchronization",
                "Added video frame thumbnail previews, resolution badges & fullscreen cinema player",
                "Added custom save folder picker with 1-tap reset to universal default BGAV Recorder path",
                "Redesigned 3-tab floating dock, left-side video/audio quality control & recording highlights",
                "Upgraded first-install permissions guide, dropdown settings, chronometer notification & floating widget"
            )
        ),
        ChangelogRelease(
            versionName = "1.0",
            dateLabel = "Nov 2026",
            highlights = listOf(
                "Crash-resilient 2-second fragmented MP4 (.m4a & .mp4) hardware recording engine",
                "Date-organized storage (<Folder>/<YYYY-MM-DD>/Audio & Video) with 300 MB safe reserve",
                "Hardware HEVC (H.265) & H.264 (AVC) encoding up to 4K 30fps with 100% offline zero-internet APK"
            )
        )
    )
}
