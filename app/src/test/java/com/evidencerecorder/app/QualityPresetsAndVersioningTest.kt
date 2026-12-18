/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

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

    @Test
    fun allAudioAndVideoQualityPresetsHaveValidMonotonicParameters() {
        assertEquals(4, AudioProfile.entries.size)
        for (a in AudioProfile.entries) {
            assertTrue(a.sampleRateHz >= 16_000)
            assertTrue(a.bitrateBps >= 24_000)
            assertTrue(a.channelCount in 1..2)
        }

        assertEquals(6, VideoQualityProfile.entries.size)
        for (v in VideoQualityProfile.entries) {
            assertTrue(v.width >= 854 && v.height >= 480)
            assertTrue(v.targetFps in 8..60)
            assertTrue(v.bitrateBps >= 250_000)
        }
    }

    @Test
    fun mp4OrientationMathProducesUprightAnglesForRearAndFrontCameras() {
        // Rear camera (typical sensorOrientation = 90)
        assertEquals(90, DeviceOrientationTracker.computeMp4OrientationDegrees(90, isFrontFacing = false, deviceClockwiseDegrees = 0))
        assertEquals(180, DeviceOrientationTracker.computeMp4OrientationDegrees(90, isFrontFacing = false, deviceClockwiseDegrees = 90))
        assertEquals(270, DeviceOrientationTracker.computeMp4OrientationDegrees(90, isFrontFacing = false, deviceClockwiseDegrees = 180))
        assertEquals(0, DeviceOrientationTracker.computeMp4OrientationDegrees(90, isFrontFacing = false, deviceClockwiseDegrees = 270))

        // Front camera (typical sensorOrientation = 270)
        assertEquals(270, DeviceOrientationTracker.computeMp4OrientationDegrees(270, isFrontFacing = true, deviceClockwiseDegrees = 0))
        assertEquals(180, DeviceOrientationTracker.computeMp4OrientationDegrees(270, isFrontFacing = true, deviceClockwiseDegrees = 90))
        assertEquals(90, DeviceOrientationTracker.computeMp4OrientationDegrees(270, isFrontFacing = true, deviceClockwiseDegrees = 180))
        assertEquals(0, DeviceOrientationTracker.computeMp4OrientationDegrees(270, isFrontFacing = true, deviceClockwiseDegrees = 270))
    }

    @Test
    fun orientationHysteresisPreventsDiagonalJitter() {
        // Within 45 + 25 = 70 degrees of current quadrant (0), stays 0
        assertEquals(0, DeviceOrientationTracker.quantizeWithHysteresis(60, currentQuadrant = 0))
        // Once tilted firmly to 85 degrees clockwise, snaps cleanly to 90
        assertEquals(90, DeviceOrientationTracker.quantizeWithHysteresis(85, currentQuadrant = 0))
    }

    @Test
    fun buildConfigFollowsTwoPartMajorMinorVersionFormat() {
        assertTrue(
            "versionName '${BuildConfig.VERSION_NAME}' must follow MAJOR.MINOR format",
            Regex("^\\d+\\.\\d+$").matches(BuildConfig.VERSION_NAME)
        )
        assertTrue("versionCode must be positive", BuildConfig.VERSION_CODE >= 1)
    }

    @Test
    fun licensingAndCreatorAttributionInvariantsAreIntact() {
        assertEquals("GPL-3.0-or-later", AppBranding.LICENSE_SPDX)
        assertTrue(AppBranding.COPYRIGHT_NOTICE.contains("Jinsu"))
        assertTrue(AppBranding.COPYRIGHT_NOTICE.contains("@jinsu-2005"))
        assertTrue(AppBranding.SECTION_7B_ATTRIBUTION_RULE.contains("Jinsu"))
        assertTrue(AppBranding.TRADEMARK_NOTICE.contains("io.github.jinsu2005.bgav"))
    }

    @Test
    fun compactByteFormatterAvoidsZeroPointZeroMb() {
        assertEquals("0 KB", formatBytesCompact(0L))
        assertEquals("18 KB", formatBytesCompact(18_432L))
        assertEquals("1.5 MB", formatBytesCompact(1_572_864L))
        assertEquals("2.00 GB", formatBytesCompact(2L * 1_073_741_824L))
    }
}
