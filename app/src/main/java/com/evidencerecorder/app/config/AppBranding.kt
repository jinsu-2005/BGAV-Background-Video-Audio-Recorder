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

    const val NOTIFICATION_CHANNEL_RECORDING = "bgav_active_recording_channel"
    const val NOTIFICATION_CHANNEL_ALERTS = "bgav_storage_thermal_alerts_channel"
    const val FOREGROUND_NOTIFICATION_ID = 4101
    const val ALERT_NOTIFICATION_ID = 4102

    val CHANGELOG_RELEASES = listOf(
        ChangelogRelease(
            versionName = "1.1",
