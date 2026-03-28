package com.evidencerecorder.app.config

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.evidencerecorder.app.recording.CaptureMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "recorder_prefs_v2")

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class AudioProfile(
    val title: String,
    val shortChip: String,
    val dropdownLabel: String,
    val subtitle: String,
    val sampleRateHz: Int,
    val bitrateBps: Int,
    val channelCount: Int,
    val estimatedMbPerHour: Int
) {
    VOICE_SAVER_24K(
        title = "Voice Saver",
        shortChip = "24k Saver",
        dropdownLabel = "Voice Saver • 24 kbps Mono (~11 MB/hr)",
        subtitle = "16 kHz • 24 kbps Mono • ~11 MB/hr",
        sampleRateHz = 16_000,
        bitrateBps = 24_000,
        channelCount = 1,
        estimatedMbPerHour = 11
    ),
    STANDARD_48K(
        title = "Standard",
        shortChip = "48k Std",
        dropdownLabel = "Standard • 48 kbps Mono (~22 MB/hr)",
        subtitle = "24 kHz • 48 kbps Mono • ~22 MB/hr",
        sampleRateHz = 24_000,
        bitrateBps = 48_000,
        channelCount = 1,
        estimatedMbPerHour = 22
    ),
    HIGH_CLARITY_96K(
        title = "High Clarity",
        shortChip = "96k High",
        dropdownLabel = "High Clarity • 96 kbps Mono (~43 MB/hr)",
        subtitle = "48 kHz • 96 kbps Mono • ~43 MB/hr",
        sampleRateHz = 48_000,
        bitrateBps = 96_000,
        channelCount = 1,
        estimatedMbPerHour = 43
    ),
    STUDIO_HD_160K(
        title = "Studio HD",
        shortChip = "160k HD",
        dropdownLabel = "Studio HD • 160 kbps Stereo (~72 MB/hr)",
        subtitle = "48 kHz • 160 kbps Stereo • ~72 MB/hr",
        sampleRateHz = 48_000,
        bitrateBps = 160_000,
        channelCount = 2,
        estimatedMbPerHour = 72
    )
}

enum class VideoQualityProfile(
    val title: String,
    val shortChip: String,
    val dockLabel: String,
    val dropdownLabel: String,
    val fileTag: String,
    val subtitle: String,
    val width: Int,
    val height: Int,
    val targetFps: Int,
    val bitrateBps: Int,
    val estimatedMbPerHour: Int
) {
    SAVER_480P_8FPS(
        title = "480p Endurance",
        shortChip = "480p 8fps",
        dockLabel = "480p 8f",
        dropdownLabel = "480p Endurance • 8 fps (~110 MB/hr)",
        fileTag = "480p8",
        subtitle = "8 fps ultra-cool • ~110 MB/hr",
        width = 854,
        height = 480,
        targetFps = 8,
        bitrateBps = 250_000,
        estimatedMbPerHour = 110
    ),
    POCKET_720P_8FPS(
        title = "720p Pocket",
        shortChip = "720p 8fps",
        dockLabel = "720p 8f",
        dropdownLabel = "720p Pocket • 8 fps (~205 MB/hr)",
        fileTag = "720p8",
        subtitle = "8 fps low-heat • ~205 MB/hr",
        width = 1280,
        height = 720,
        targetFps = 8,
        bitrateBps = 450_000,
        estimatedMbPerHour = 205
    ),
    SMOOTH_720P_30FPS(
        title = "720p Smooth",
        shortChip = "720p 30fps",
        dockLabel = "720p 30",
        dropdownLabel = "720p Smooth • 30 fps (~675 MB/hr)",
        fileTag = "720p30",
        subtitle = "30 fps balanced • ~675 MB/hr",
        width = 1280,
        height = 720,
        targetFps = 30,
        bitrateBps = 1_500_000,
        estimatedMbPerHour = 675
    ),
    FULL_1080P_30FPS(
        title = "1080p Full HD",
        shortChip = "1080p 30fps",
        dockLabel = "1080p 30",
        dropdownLabel = "1080p Full HD • 30 fps (~1.5 GB/hr)",
        fileTag = "1080p30",
        subtitle = "30 fps crisp • ~1.5 GB/hr",
        width = 1920,
