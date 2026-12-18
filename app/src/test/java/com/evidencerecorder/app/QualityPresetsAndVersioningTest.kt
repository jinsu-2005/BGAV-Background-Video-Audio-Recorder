/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app

import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.config.AppThemeMode
import com.evidencerecorder.app.config.AudioProfile
import com.evidencerecorder.app.config.AutoSplitInterval
import com.evidencerecorder.app.config.RecorderSettings
import com.evidencerecorder.app.config.SettingsRepository
import com.evidencerecorder.app.config.StorageRateCalculator
import com.evidencerecorder.app.config.VideoCodecPreference
import com.evidencerecorder.app.config.VideoQualityProfile
import com.evidencerecorder.app.recording.DeviceOrientationTracker
import com.evidencerecorder.app.recording.FloatingRadialLayoutMath
import com.evidencerecorder.app.recording.ThermalAndStorageMonitor
import com.evidencerecorder.app.ui.components.DeviceSpecFormatter
import com.evidencerecorder.app.ui.components.formatBytesCompact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityPresetsAndVersioningTest {

    @Test
    fun brandingMatchesExactBgavIdentityAnd77CharShortDescription() {
        assertEquals("BGAV: Background Video Recorder", AppBranding.APP_FULL_NAME)
        assertEquals("BGAV Rec", AppBranding.APP_SHORT_NAME)
        assertEquals("Made with ♥ by Jinsu J", AppBranding.MADE_WITH_LOVE_BY)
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
    fun defaultPreferencesMatchV2ErgonomicRules() {
        val defaults = RecorderSettings()
        assertEquals(AppThemeMode.DARK, defaults.themeMode)
        assertFalse(defaults.useDynamicColor)
        assertEquals(AutoSplitInterval.OFF, defaults.autoSplitInterval)
        assertFalse(defaults.floatingButtonEnabled)
        assertEquals(32, SettingsRepository.DEFAULT_WIDGET_SIZE_DP)
        assertEquals(32, defaults.floatingButtonSizeDp)
        assertFalse(defaults.showFloatingTimer)
        assertTrue(defaults.floatingButtonSizeDp in SettingsRepository.MIN_WIDGET_SIZE_DP..SettingsRepository.MAX_WIDGET_SIZE_DP)
        assertEquals(28, SettingsRepository.MIN_WIDGET_SIZE_DP)
        assertFalse(defaults.micRequestedOnce)
        assertFalse(defaults.cameraRequestedOnce)
        assertFalse(defaults.notificationsRequestedOnce)
    }

    @Test
    fun lowStorageAlertTriggersAtThresholdAndStopsAt300MbReserve() {
        val total = 128_000_000_000L

        val plenty = ThermalAndStorageMonitor.evaluateFreeStorageBytes(15_000_000_000L, total, alertThresholdGb = 2)
        assertFalse(plenty.isLowSpaceWarning)
        assertFalse(plenty.mustStopSafely)
        assertNull(plenty.warningMessage)

        val under2Gb = ThermalAndStorageMonitor.evaluateFreeStorageBytes(1_800_000_000L, total, alertThresholdGb = 2)
        assertTrue(under2Gb.isLowSpaceWarning)
        assertFalse(under2Gb.mustStopSafely)
        assertEquals("Low storage: 1.8 GB remaining.", under2Gb.warningMessage)

        val under1Gb = ThermalAndStorageMonitor.evaluateFreeStorageBytes(750_000_000L, total, alertThresholdGb = 2)
        assertTrue(under1Gb.isLowSpaceWarning)
        assertFalse(under1Gb.mustStopSafely)
        assertEquals("Low storage: 750 MB remaining.", under1Gb.warningMessage)

        val criticalReserve = ThermalAndStorageMonitor.evaluateFreeStorageBytes(250_000_000L, total, alertThresholdGb = 2)
        assertTrue(criticalReserve.isLowSpaceWarning)
        assertTrue(criticalReserve.mustStopSafely)
        assertEquals("Storage full (250 MB left). Saved & stopped safely.", criticalReserve.warningMessage)
    }

    @Test
    fun semicircleFloatingRadialMenuOrientsCorrectlyInAllScreenZones() {
        val screenW = 1080
        val topClearance = 360f
        assertEquals(
            FloatingRadialLayoutMath.RadialAnchorZone.LEFT_EDGE,
            FloatingRadialLayoutMath.resolveZone(80f, 900f, screenW, topClearance)
        )
        assertEquals(
            FloatingRadialLayoutMath.RadialAnchorZone.RIGHT_EDGE,
            FloatingRadialLayoutMath.resolveZone(1000f, 900f, screenW, topClearance)
        )
        assertEquals(
            FloatingRadialLayoutMath.RadialAnchorZone.CENTER_ABOVE,
            FloatingRadialLayoutMath.resolveZone(540f, 900f, screenW, topClearance)
        )
        assertEquals(
            FloatingRadialLayoutMath.RadialAnchorZone.CENTER_BELOW,
            FloatingRadialLayoutMath.resolveZone(540f, 200f, screenW, topClearance)
        )

        val leftOffsets = FloatingRadialLayoutMath.computeButtonOffsets(
            FloatingRadialLayoutMath.RadialAnchorZone.LEFT_EDGE, 3, 180f
        )
        assertEquals(3, leftOffsets.size)
        assertTrue("Left-edge semicircle must open rightward (dx > 0)", leftOffsets.all { it.first > 0f })

        val rightOffsets = FloatingRadialLayoutMath.computeButtonOffsets(
            FloatingRadialLayoutMath.RadialAnchorZone.RIGHT_EDGE, 4, 180f
        )
        assertEquals(4, rightOffsets.size)
        assertTrue("Right-edge semicircle must open leftward (dx < 0)", rightOffsets.all { it.first < 0f })

        val aboveOffsets = FloatingRadialLayoutMath.computeButtonOffsets(
            FloatingRadialLayoutMath.RadialAnchorZone.CENTER_ABOVE, 3, 180f
        )
        assertTrue("Center-above semicircle must open upward (dy < 0)", aboveOffsets.all { it.second < 0f })

        val belowOffsets = FloatingRadialLayoutMath.computeButtonOffsets(
            FloatingRadialLayoutMath.RadialAnchorZone.CENTER_BELOW, 3, 180f
        )
        assertTrue("Center-below semicircle must open downward (dy > 0)", belowOffsets.all { it.second > 0f })
    }

    @Test
    fun deviceSpecFormatterCleansManufacturerModelAndChipset() {
        assertEquals(
            "Motorola Moto G57 Power",
            DeviceSpecFormatter.formatDeviceDisplayName("motorola", "moto g57 power")
        )
        assertEquals(
            "Google Pixel 9 Pro",
            DeviceSpecFormatter.formatDeviceDisplayName("Google", "Google Pixel 9 Pro")
        )
        assertEquals(
            "Samsung SM-S928B",
            DeviceSpecFormatter.formatDeviceDisplayName("samsung", "SM-S928B")
        )
        assertEquals(
            "SM6435 • arm64-v8a",
            DeviceSpecFormatter.formatChipsetAndAbi("SM6435", "arm64-v8a")
        )
        assertEquals(
            "arm64-v8a",
            DeviceSpecFormatter.formatChipsetAndAbi("unknown", "arm64-v8a")
        )
    }

    @Test
    fun exactStorageRateCalculatorComputesAccurateMbAndGbPerHour() {
        // 24 kbps = 24,000 * 3600 / 8,000,000 = 10.8 MB/hr -> ~11 MB/hr
        assertEquals("~11 MB/hr", StorageRateCalculator.formatEstimatedPerHour(24_000L))
        // 96 kbps = 43.2 MB/hr -> ~43 MB/hr
        assertEquals("~43 MB/hr", StorageRateCalculator.formatEstimatedPerHour(96_000L))
        // 160 kbps = 72.0 MB/hr -> ~72 MB/hr
        assertEquals("~72 MB/hr", StorageRateCalculator.formatEstimatedPerHour(160_000L))
        // 1080p 30fps HEVC (2,500,000) + 96k audio (96,000) = 2,596,000 bps -> 1168.2 MB/hr -> ~1.17 GB/hr
        assertEquals(
            "~1.17 GB/hr",
            VideoQualityProfile.FULL_1080P_30FPS.exactRateText(VideoCodecPreference.HEVC_H265, AudioProfile.HIGH_CLARITY_96K)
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
            assertTrue(v.hevcBitrateBps < v.avcBitrateBps)
        }
    }

    @Test
    fun mp4OrientationMathProducesUprightAnglesForRearAndFrontCameras() {
        assertEquals(90, DeviceOrientationTracker.computeMp4OrientationDegrees(90, isFrontFacing = false, deviceClockwiseDegrees = 0))
        assertEquals(180, DeviceOrientationTracker.computeMp4OrientationDegrees(90, isFrontFacing = false, deviceClockwiseDegrees = 90))
        assertEquals(270, DeviceOrientationTracker.computeMp4OrientationDegrees(90, isFrontFacing = false, deviceClockwiseDegrees = 180))
        assertEquals(0, DeviceOrientationTracker.computeMp4OrientationDegrees(90, isFrontFacing = false, deviceClockwiseDegrees = 270))

        assertEquals(270, DeviceOrientationTracker.computeMp4OrientationDegrees(270, isFrontFacing = true, deviceClockwiseDegrees = 0))
        assertEquals(180, DeviceOrientationTracker.computeMp4OrientationDegrees(270, isFrontFacing = true, deviceClockwiseDegrees = 90))
        assertEquals(90, DeviceOrientationTracker.computeMp4OrientationDegrees(270, isFrontFacing = true, deviceClockwiseDegrees = 180))
        assertEquals(0, DeviceOrientationTracker.computeMp4OrientationDegrees(270, isFrontFacing = true, deviceClockwiseDegrees = 270))
    }

    @Test
    fun orientationHysteresisPreventsDiagonalJitter() {
        assertEquals(0, DeviceOrientationTracker.quantizeWithHysteresis(60, currentQuadrant = 0))
        assertEquals(90, DeviceOrientationTracker.quantizeWithHysteresis(85, currentQuadrant = 0))
    }

    @Test
    fun buildConfigFollowsTwoPartMajorMinorVersionFormat() {
        assertEquals("2.0", BuildConfig.VERSION_NAME)
        assertTrue(
            "versionName '${BuildConfig.VERSION_NAME}' must follow MAJOR.MINOR format",
            Regex("^\\d+\\.\\d+$").matches(BuildConfig.VERSION_NAME)
        )
        assertTrue("versionCode must be >= 200 for v2.0", BuildConfig.VERSION_CODE >= 200)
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
