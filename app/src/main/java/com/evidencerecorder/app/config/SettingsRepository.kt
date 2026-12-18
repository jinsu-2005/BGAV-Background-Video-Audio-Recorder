/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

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
        height = 1080,
        targetFps = 30,
        bitrateBps = 3_500_000,
        estimatedMbPerHour = 1550
    ),
    SMOOTH_1080P_60FPS(
        title = "1080p 60fps",
        shortChip = "1080p 60fps",
        dockLabel = "1080p 60",
        dropdownLabel = "1080p Smooth • 60 fps (~2.7 GB/hr)",
        fileTag = "1080p60",
        subtitle = "60 fps fluid motion • ~2.7 GB/hr",
        width = 1920,
        height = 1080,
        targetFps = 60,
        bitrateBps = 6_000_000,
        estimatedMbPerHour = 2700
    ),
    UHD_4K_30FPS(
        title = "4K Ultra HD",
        shortChip = "4K 30fps",
        dockLabel = "4K 30",
        dropdownLabel = "4K Ultra HD • 30 fps (~5.4 GB/hr)",
        fileTag = "4K30",
        subtitle = "2160p max detail • ~5.4 GB/hr",
        width = 3840,
        height = 2160,
        targetFps = 30,
        bitrateBps = 12_000_000,
        estimatedMbPerHour = 5400
    )
}

enum class VideoCodecPreference(val title: String, val shortBadge: String) {
    HEVC_H265("HEVC (H.265)", "HEVC"),
    AVC_H264("H.264 (AVC)", "H.264")
}

enum class AutoSplitInterval(val minutes: Int, val label: String) {
    OFF(0, "Off"),
    MIN_5(5, "5 min"),
    MIN_10(10, "10 min"),
    MIN_30(30, "30 min")
}

enum class CameraLensPreference(val label: String) {
    BACK("Rear"),
    FRONT("Front")
}

data class RecorderSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val useDynamicColor: Boolean = true,
    val lastCaptureMode: CaptureMode = CaptureMode.AUDIO,
    val audioProfile: AudioProfile = AudioProfile.HIGH_CLARITY_96K,
    val videoProfile: VideoQualityProfile = VideoQualityProfile.FULL_1080P_30FPS,
    val videoCodec: VideoCodecPreference = VideoCodecPreference.HEVC_H265,
    val cameraLens: CameraLensPreference = CameraLensPreference.BACK,
    val showVideoPreview: Boolean = true,
    val autoSplitInterval: AutoSplitInterval = AutoSplitInterval.MIN_10,
    val lowStorageAlertGb: Int = 2,
    val customSaveTreeUri: String = "",
    val customSaveDirPath: String = "",
    val floatingButtonEnabled: Boolean = false,
    val floatingButtonSizeDp: Int = 56,
    val floatingButtonAnimated: Boolean = true,
    val onboardingDismissed: Boolean = false,
    val corePermissionsRequestedOnce: Boolean = false
) {
    val hasCustomSavePath: Boolean
        get() = customSaveDirPath.isNotBlank() || customSaveTreeUri.isNotBlank()
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val LAST_CAPTURE_MODE = stringPreferencesKey("last_capture_mode")
        val AUDIO_PROFILE = stringPreferencesKey("audio_profile")
        val VIDEO_PROFILE = stringPreferencesKey("video_profile")
        val VIDEO_CODEC = stringPreferencesKey("video_codec")
        val CAMERA_LENS = stringPreferencesKey("camera_lens")
        val SHOW_VIDEO_PREVIEW = booleanPreferencesKey("show_video_preview")
        val AUTO_SPLIT = stringPreferencesKey("auto_split")
        val LOW_STORAGE_ALERT_GB = intPreferencesKey("low_storage_alert_gb")
        val CUSTOM_SAVE_TREE_URI = stringPreferencesKey("custom_save_tree_uri")
        val CUSTOM_SAVE_DIR_PATH = stringPreferencesKey("custom_save_dir_path")
        val FLOATING_ENABLED = booleanPreferencesKey("floating_enabled")
        val FLOATING_SIZE_DP = intPreferencesKey("floating_size_dp")
        val FLOATING_ANIMATED = booleanPreferencesKey("floating_animated")
        val ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
        val CORE_PERMS_REQUESTED_ONCE = booleanPreferencesKey("core_perms_requested_once")
    }

    val settingsFlow: Flow<RecorderSettings> = context.settingsDataStore.data.map { prefs ->
        RecorderSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { n -> AppThemeMode.entries.firstOrNull { it.name == n } }
                ?: AppThemeMode.SYSTEM,
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: true,
            lastCaptureMode = prefs[Keys.LAST_CAPTURE_MODE]?.let { n -> CaptureMode.entries.firstOrNull { it.name == n } }
                ?: CaptureMode.AUDIO,
            audioProfile = prefs[Keys.AUDIO_PROFILE]?.let { n -> AudioProfile.entries.firstOrNull { it.name == n } }
                ?: AudioProfile.HIGH_CLARITY_96K,
            videoProfile = prefs[Keys.VIDEO_PROFILE]?.let { n -> VideoQualityProfile.entries.firstOrNull { it.name == n } }
                ?: VideoQualityProfile.FULL_1080P_30FPS,
            videoCodec = prefs[Keys.VIDEO_CODEC]?.let { n -> VideoCodecPreference.entries.firstOrNull { it.name == n } }
                ?: VideoCodecPreference.HEVC_H265,
            cameraLens = prefs[Keys.CAMERA_LENS]?.let { n -> CameraLensPreference.entries.firstOrNull { it.name == n } }
                ?: CameraLensPreference.BACK,
            showVideoPreview = prefs[Keys.SHOW_VIDEO_PREVIEW] ?: true,
            autoSplitInterval = prefs[Keys.AUTO_SPLIT]?.let { n -> AutoSplitInterval.entries.firstOrNull { it.name == n } }
                ?: AutoSplitInterval.MIN_10,
            lowStorageAlertGb = (prefs[Keys.LOW_STORAGE_ALERT_GB] ?: 2).coerceIn(1, 10),
            customSaveTreeUri = prefs[Keys.CUSTOM_SAVE_TREE_URI] ?: "",
            customSaveDirPath = prefs[Keys.CUSTOM_SAVE_DIR_PATH] ?: "",
            floatingButtonEnabled = prefs[Keys.FLOATING_ENABLED] ?: false,
            floatingButtonSizeDp = (prefs[Keys.FLOATING_SIZE_DP] ?: 56).coerceIn(44, 76),
            floatingButtonAnimated = prefs[Keys.FLOATING_ANIMATED] ?: true,
            onboardingDismissed = prefs[Keys.ONBOARDING_DISMISSED] ?: false,
            corePermissionsRequestedOnce = prefs[Keys.CORE_PERMS_REQUESTED_ONCE] ?: false
        )
    }

    suspend fun getSnapshot(): RecorderSettings = settingsFlow.first()

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setLastCaptureMode(mode: CaptureMode) {
        context.settingsDataStore.edit { it[Keys.LAST_CAPTURE_MODE] = mode.name }
    }

    suspend fun setAudioProfile(profile: AudioProfile) {
        context.settingsDataStore.edit { it[Keys.AUDIO_PROFILE] = profile.name }
    }

    suspend fun setVideoProfile(profile: VideoQualityProfile) {
        context.settingsDataStore.edit { it[Keys.VIDEO_PROFILE] = profile.name }
    }

    suspend fun setVideoCodec(codec: VideoCodecPreference) {
        context.settingsDataStore.edit { it[Keys.VIDEO_CODEC] = codec.name }
    }

    suspend fun setCameraLens(lens: CameraLensPreference) {
        context.settingsDataStore.edit { it[Keys.CAMERA_LENS] = lens.name }
    }

    suspend fun setShowVideoPreview(show: Boolean) {
        context.settingsDataStore.edit { it[Keys.SHOW_VIDEO_PREVIEW] = show }
    }

    suspend fun setAutoSplitInterval(interval: AutoSplitInterval) {
        context.settingsDataStore.edit { it[Keys.AUTO_SPLIT] = interval.name }
    }

    suspend fun setLowStorageAlertGb(gb: Int) {
        context.settingsDataStore.edit { it[Keys.LOW_STORAGE_ALERT_GB] = gb.coerceIn(1, 10) }
    }

    suspend fun setCustomSaveLocation(treeUri: String, resolvedDirPath: String) {
        context.settingsDataStore.edit {
            it[Keys.CUSTOM_SAVE_TREE_URI] = treeUri
            it[Keys.CUSTOM_SAVE_DIR_PATH] = resolvedDirPath
        }
    }

    suspend fun resetSaveLocationToDefault() {
        context.settingsDataStore.edit {
            it[Keys.CUSTOM_SAVE_TREE_URI] = ""
            it[Keys.CUSTOM_SAVE_DIR_PATH] = ""
        }
    }

    suspend fun setFloatingButtonEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.FLOATING_ENABLED] = enabled }
    }

    suspend fun setFloatingButtonSizeDp(dp: Int) {
        context.settingsDataStore.edit { it[Keys.FLOATING_SIZE_DP] = dp.coerceIn(44, 76) }
    }

    suspend fun setFloatingButtonAnimated(animated: Boolean) {
        context.settingsDataStore.edit { it[Keys.FLOATING_ANIMATED] = animated }
    }

    suspend fun setOnboardingDismissed(dismissed: Boolean) {
        context.settingsDataStore.edit { it[Keys.ONBOARDING_DISMISSED] = dismissed }
    }

    suspend fun setCorePermissionsRequestedOnce(requested: Boolean) {
        context.settingsDataStore.edit { it[Keys.CORE_PERMS_REQUESTED_ONCE] = requested }
    }
}
