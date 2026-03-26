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
