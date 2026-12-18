/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.config

import android.Manifest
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
import java.util.Locale
import kotlin.math.roundToInt

private val Context.settingsDataStore by preferencesDataStore(name = "recorder_prefs_v2")

/**
 * Pure exact bitrate-to-storage calculator:
 * `MB/hr = (totalBitsPerSecond * 3600) / (8 * 1_000_000) = totalBitrateBps * 0.00045`
 */
object StorageRateCalculator {
    fun exactMbPerHour(totalBitrateBps: Long): Double =
        (totalBitrateBps.coerceAtLeast(0L) * 3600.0) / 8_000_000.0

    fun formatEstimatedPerHour(totalBitrateBps: Long): String {
        val mb = exactMbPerHour(totalBitrateBps)
        return when {
            mb >= 1000.0 -> String.format(Locale.US, "~%.2f GB/hr", mb / 1000.0)
            mb >= 10.0 -> String.format(Locale.US, "~%d MB/hr", mb.roundToInt())
            else -> String.format(Locale.US, "~%.1f MB/hr", mb)
        }
    }
}

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class AudioProfile(
    val title: String,
    val shortChip: String,
    val sampleRateHz: Int,
    val bitrateBps: Int,
    val channelCount: Int
) {
    VOICE_SAVER_24K(
        title = "Voice Saver",
        shortChip = "24k Saver",
        sampleRateHz = 16_000,
        bitrateBps = 24_000,
        channelCount = 1
    ),
    STANDARD_48K(
        title = "Standard",
        shortChip = "48k Std",
        sampleRateHz = 24_000,
        bitrateBps = 48_000,
        channelCount = 1
    ),
    HIGH_CLARITY_96K(
        title = "High Clarity",
        shortChip = "96k High",
        sampleRateHz = 48_000,
        bitrateBps = 96_000,
        channelCount = 1
    ),
    STUDIO_HD_160K(
        title = "Studio HD",
        shortChip = "160k HD",
        sampleRateHz = 48_000,
        bitrateBps = 160_000,
        channelCount = 2
    );

    val channelLabel: String
        get() = if (channelCount == 2) "Stereo" else "Mono"

    val exactRateText: String
        get() = StorageRateCalculator.formatEstimatedPerHour(bitrateBps.toLong())

    val subtitle: String
        get() = "${sampleRateHz / 1000} kHz • ${bitrateBps / 1000} kbps $channelLabel • $exactRateText"

    val dropdownLabel: String
        get() = "$title • ${bitrateBps / 1000} kbps $channelLabel ($exactRateText)"
}

enum class VideoQualityProfile(
    val title: String,
    val shortChip: String,
    val dockLabel: String,
    val fileTag: String,
    val width: Int,
    val height: Int,
    val targetFps: Int,
    val hevcBitrateBps: Int,
    val avcBitrateBps: Int,
    val thermalTag: String
) {
    SAVER_480P_8FPS(
        title = "480p Endurance",
        shortChip = "480p 8fps",
        dockLabel = "480p 8f",
        fileTag = "480p8",
        width = 854,
        height = 480,
        targetFps = 8,
        hevcBitrateBps = 200_000,
        avcBitrateBps = 280_000,
        thermalTag = "8 fps ultra-cool"
    ),
    POCKET_720P_8FPS(
        title = "720p Pocket",
        shortChip = "720p 8fps",
        dockLabel = "720p 8f",
        fileTag = "720p8",
        width = 1280,
        height = 720,
        targetFps = 8,
        hevcBitrateBps = 360_000,
        avcBitrateBps = 520_000,
        thermalTag = "8 fps low-heat"
    ),
    SMOOTH_720P_30FPS(
        title = "720p Smooth",
        shortChip = "720p 30fps",
        dockLabel = "720p 30",
        fileTag = "720p30",
        width = 1280,
        height = 720,
        targetFps = 30,
        hevcBitrateBps = 1_200_000,
        avcBitrateBps = 1_800_000,
        thermalTag = "30 fps balanced"
    ),
    FULL_1080P_30FPS(
        title = "1080p Full HD",
        shortChip = "1080p 30fps",
        dockLabel = "1080p 30",
        fileTag = "1080p30",
        width = 1920,
        height = 1080,
        targetFps = 30,
        hevcBitrateBps = 2_500_000,
        avcBitrateBps = 3_600_000,
        thermalTag = "30 fps crisp"
    ),
    SMOOTH_1080P_60FPS(
        title = "1080p 60fps",
        shortChip = "1080p 60fps",
        dockLabel = "1080p 60",
        fileTag = "1080p60",
        width = 1920,
        height = 1080,
        targetFps = 60,
        hevcBitrateBps = 4_500_000,
        avcBitrateBps = 6_400_000,
        thermalTag = "60 fps fluid"
    ),
    UHD_4K_30FPS(
        title = "4K Ultra HD",
        shortChip = "4K 30fps",
        dockLabel = "4K 30",
        fileTag = "4K30",
        width = 3840,
        height = 2160,
        targetFps = 30,
        hevcBitrateBps = 9_500_000,
        avcBitrateBps = 13_500_000,
        thermalTag = "2160p max detail"
    );

    val bitrateBps: Int
        get() = hevcBitrateBps

    fun effectiveBitrateBps(codec: VideoCodecPreference): Int =
        if (codec == VideoCodecPreference.HEVC_H265) hevcBitrateBps else avcBitrateBps

    fun exactRateText(
        codec: VideoCodecPreference = VideoCodecPreference.HEVC_H265,
        audioProfile: AudioProfile = AudioProfile.HIGH_CLARITY_96K
    ): String {
        val totalBps = effectiveBitrateBps(codec).toLong() + audioProfile.bitrateBps.toLong()
        return StorageRateCalculator.formatEstimatedPerHour(totalBps)
    }

    fun formattedSubtitle(
        codec: VideoCodecPreference = VideoCodecPreference.HEVC_H265,
        audioProfile: AudioProfile = AudioProfile.HIGH_CLARITY_96K
    ): String = "$thermalTag • ${exactRateText(codec, audioProfile)}"

    fun formattedDropdownLabel(
        codec: VideoCodecPreference = VideoCodecPreference.HEVC_H265,
        audioProfile: AudioProfile = AudioProfile.HIGH_CLARITY_96K
    ): String = "$title • $targetFps fps (${exactRateText(codec, audioProfile)})"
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
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val useDynamicColor: Boolean = false,
    val lastCaptureMode: CaptureMode = CaptureMode.AUDIO,
    val audioProfile: AudioProfile = AudioProfile.HIGH_CLARITY_96K,
    val videoProfile: VideoQualityProfile = VideoQualityProfile.FULL_1080P_30FPS,
    val videoCodec: VideoCodecPreference = VideoCodecPreference.HEVC_H265,
    val cameraLens: CameraLensPreference = CameraLensPreference.BACK,
    val showVideoPreview: Boolean = true,
    val autoSplitInterval: AutoSplitInterval = AutoSplitInterval.OFF,
    val lowStorageAlertGb: Int = 2,
    val customSaveTreeUri: String = "",
    val customSaveDirPath: String = "",
    val floatingButtonEnabled: Boolean = false,
    val floatingButtonSizeDp: Int = 32,
    val floatingButtonAnimated: Boolean = true,
    val showFloatingTimer: Boolean = false,
    val onboardingDismissed: Boolean = false,
    val micRequestedOnce: Boolean = false,
    val cameraRequestedOnce: Boolean = false,
    val notificationsRequestedOnce: Boolean = false
) {
    val hasCustomSavePath: Boolean
        get() = customSaveDirPath.isNotBlank() || customSaveTreeUri.isNotBlank()

    fun wasPermissionRequestedBefore(permission: String): Boolean = when (permission) {
        Manifest.permission.RECORD_AUDIO -> micRequestedOnce
        Manifest.permission.CAMERA -> cameraRequestedOnce
        Manifest.permission.POST_NOTIFICATIONS -> notificationsRequestedOnce
        else -> false
    }
}

class SettingsRepository(private val context: Context) {

    companion object {
        const val MIN_WIDGET_SIZE_DP = 28
        const val MAX_WIDGET_SIZE_DP = 72
        const val DEFAULT_WIDGET_SIZE_DP = 32
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode_v2")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color_v2")
        val LAST_CAPTURE_MODE = stringPreferencesKey("last_capture_mode")
        val AUDIO_PROFILE = stringPreferencesKey("audio_profile")
        val VIDEO_PROFILE = stringPreferencesKey("video_profile")
        val VIDEO_CODEC = stringPreferencesKey("video_codec")
        val CAMERA_LENS = stringPreferencesKey("camera_lens")
        val SHOW_VIDEO_PREVIEW = booleanPreferencesKey("show_video_preview")
        val AUTO_SPLIT = stringPreferencesKey("auto_split_v2")
        val LOW_STORAGE_ALERT_GB = intPreferencesKey("low_storage_alert_gb")
        val CUSTOM_SAVE_TREE_URI = stringPreferencesKey("custom_save_tree_uri")
        val CUSTOM_SAVE_DIR_PATH = stringPreferencesKey("custom_save_dir_path")
        val FLOATING_ENABLED = booleanPreferencesKey("floating_enabled")
        val FLOATING_SIZE_DP = intPreferencesKey("floating_size_dp_v3")
        val FLOATING_ANIMATED = booleanPreferencesKey("floating_animated")
        val SHOW_FLOATING_TIMER = booleanPreferencesKey("show_floating_timer_v2")
        val ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
        val MIC_REQUESTED_ONCE = booleanPreferencesKey("mic_requested_once")
        val CAM_REQUESTED_ONCE = booleanPreferencesKey("cam_requested_once")
        val NOTIF_REQUESTED_ONCE = booleanPreferencesKey("notif_requested_once")
    }

    val settingsFlow: Flow<RecorderSettings> = context.settingsDataStore.data.map { prefs ->
        RecorderSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { n -> AppThemeMode.entries.firstOrNull { it.name == n } }
                ?: AppThemeMode.DARK,
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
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
                ?: AutoSplitInterval.OFF,
            lowStorageAlertGb = (prefs[Keys.LOW_STORAGE_ALERT_GB] ?: 2).coerceIn(1, 10),
            customSaveTreeUri = prefs[Keys.CUSTOM_SAVE_TREE_URI] ?: "",
            customSaveDirPath = prefs[Keys.CUSTOM_SAVE_DIR_PATH] ?: "",
            floatingButtonEnabled = prefs[Keys.FLOATING_ENABLED] ?: false,
            floatingButtonSizeDp = (prefs[Keys.FLOATING_SIZE_DP] ?: DEFAULT_WIDGET_SIZE_DP)
                .coerceIn(MIN_WIDGET_SIZE_DP, MAX_WIDGET_SIZE_DP),
            floatingButtonAnimated = prefs[Keys.FLOATING_ANIMATED] ?: true,
            showFloatingTimer = prefs[Keys.SHOW_FLOATING_TIMER] ?: false,
            onboardingDismissed = prefs[Keys.ONBOARDING_DISMISSED] ?: false,
            micRequestedOnce = prefs[Keys.MIC_REQUESTED_ONCE] ?: false,
            cameraRequestedOnce = prefs[Keys.CAM_REQUESTED_ONCE] ?: false,
            notificationsRequestedOnce = prefs[Keys.NOTIF_REQUESTED_ONCE] ?: false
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
        context.settingsDataStore.edit {
            it[Keys.FLOATING_SIZE_DP] = dp.coerceIn(MIN_WIDGET_SIZE_DP, MAX_WIDGET_SIZE_DP)
        }
    }

    suspend fun setFloatingButtonAnimated(animated: Boolean) {
        context.settingsDataStore.edit { it[Keys.FLOATING_ANIMATED] = animated }
    }

    suspend fun setShowFloatingTimer(show: Boolean) {
        context.settingsDataStore.edit { it[Keys.SHOW_FLOATING_TIMER] = show }
    }

    suspend fun setOnboardingDismissed(dismissed: Boolean) {
        context.settingsDataStore.edit { it[Keys.ONBOARDING_DISMISSED] = dismissed }
    }

    suspend fun markPermissionsRequested(permissions: Collection<String>) {
        context.settingsDataStore.edit { prefs ->
            for (perm in permissions) {
                when (perm) {
                    Manifest.permission.RECORD_AUDIO -> prefs[Keys.MIC_REQUESTED_ONCE] = true
                    Manifest.permission.CAMERA -> prefs[Keys.CAM_REQUESTED_ONCE] = true
                    Manifest.permission.POST_NOTIFICATIONS -> prefs[Keys.NOTIF_REQUESTED_ONCE] = true
                }
            }
        }
    }
}
