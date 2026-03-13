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
