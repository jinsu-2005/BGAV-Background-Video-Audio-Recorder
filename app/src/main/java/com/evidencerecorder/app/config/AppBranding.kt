/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.config

/**
 * Single source of truth for BGAV product identity, launcher & search metadata,
 * universal default internal storage folder, creator attribution, and external links.
 * Release changelogs live directly on GitHub Releases rather than hardcoded inside the app.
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

    const val DEVELOPER_NAME = "Jinsu J"
    const val DEVELOPER_HANDLE = "@jinsu-2005"
    const val DEVELOPER_EMAIL = "jinsu.j2005@gmail.com"
    const val MADE_WITH_LOVE_BY = "Made with ♥ by Jinsu J"

    const val GITHUB_PROFILE_URL = "https://github.com/jinsu-2005"
    const val GITHUB_REPO_URL = "https://github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder"
    const val GITHUB_PAGES_URL = "https://jinsu-2005.github.io/BGAV-Background-Video-Audio-Recorder/"
    const val GITHUB_ISSUES_URL = "$GITHUB_REPO_URL/issues"
    const val GITHUB_RELEASES_URL = "$GITHUB_REPO_URL/releases"
    const val GITHUB_LICENSE_URL = "$GITHUB_REPO_URL/blob/main/LICENSE"
    const val GITHUB_CONTRIBUTING_URL = "$GITHUB_REPO_URL/blob/main/CONTRIBUTING.md"
    const val GITHUB_TRADEMARK_URL = "$GITHUB_REPO_URL/blob/main/TRADEMARK.md"

    const val LICENSE_NAME = "GNU GPL v3.0"
    const val LICENSE_SPDX = "GPL-3.0-or-later"
    const val COPYRIGHT_NOTICE = "Copyright © 2025–2026 Jinsu J (@jinsu-2005)"
    const val SECTION_7B_ATTRIBUTION_RULE =
        "Under GNU GPLv3 Sections 5(d) & 7(b), all forks and modified versions must remain free & open-source and preserve Original Creator attribution to Jinsu (@jinsu-2005) in source headers, NOTICE, AUTHORS.md, and this About screen."
    const val TRADEMARK_NOTICE =
        "BGAV, BGAV Rec, BGAV: Background Video Recorder, io.github.jinsu2005.bgav, and the BGAV studio lens logo are reserved by Jinsu (@jinsu-2005). Official unmodified F-Droid builds are expressly authorized; third-party modified forks must rebrand."

    const val NOTIFICATION_CHANNEL_RECORDING = "bgav_active_recording_channel"
    const val NOTIFICATION_CHANNEL_ALERTS = "bgav_storage_thermal_alerts_channel"
    const val FOREGROUND_NOTIFICATION_ID = 4101
    const val ALERT_NOTIFICATION_ID = 4102
}
