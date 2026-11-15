package com.evidencerecorder.app

import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.config.AudioProfile
import com.evidencerecorder.app.config.VideoQualityProfile
import com.evidencerecorder.app.recording.DeviceOrientationTracker
import com.evidencerecorder.app.ui.components.formatBytesCompact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityPresetsAndVersioningTest {

    @Test
    fun brandingMatchesExactBgavIdentityAnd77CharShortDescription() {
        assertEquals("BGAV: Background Video Recorder", AppBranding.APP_FULL_NAME)
        assertEquals("BGAV Rec", AppBranding.APP_SHORT_NAME)
        assertEquals(
            "Offline background audio & video recorder. Screen-off, smart voice, zero ads.",
            AppBranding.SHORT_DESCRIPTION
        )
        assertEquals(77, AppBranding.SHORT_DESCRIPTION.length)
        assertEquals(
            "https://github.com/jinsu-2005/BGAV-Background-Video-Audio-Recorder",
            AppBranding.GITHUB_REPO_URL
        )
    }

