/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.recording

import com.evidencerecorder.app.config.AudioProfile
import com.evidencerecorder.app.config.CameraLensPreference
import com.evidencerecorder.app.config.VideoQualityProfile

enum class CaptureMode(val label: String) {
    AUDIO("Audio"),
    VIDEO("Video");

    val usesCamera: Boolean
        get() = this == VIDEO
}

data class EncoderCapabilityReport(
    val hasHardwareHevc: Boolean,
    val hevcEncoderName: String?,
    val hasHardwareAvc: Boolean,
    val avcEncoderName: String?,
    val hasHardwareAv1: Boolean = false,
    val av1EncoderName: String? = null,
    val preferredVideoMime: String,
    val preferredVideoLabel: String
)

data class LiveRecordingState(
    val isRecording: Boolean = false,
    val captureMode: CaptureMode = CaptureMode.AUDIO,
    val cameraLens: CameraLensPreference = CameraLensPreference.BACK,
    val audioProfile: AudioProfile = AudioProfile.HIGH_CLARITY_96K,
    val videoProfile: VideoQualityProfile = VideoQualityProfile.FULL_1080P_30FPS,
    val activeVideoCodecLabel: String = "HEVC",
    val currentFileName: String = "",
    val sessionStartedElapsedMs: Long = 0L,
    val segmentStartedElapsedMs: Long = 0L,
    val currentPartNumber: Int = 1,
    val audioLevelNormalized: Float = 0f,
    val audioInterruptedByCall: Boolean = false,
    val thermalStatusLabel: String = "Normal",
    val lowStorageWarning: String? = null,
    val lastErrorBanner: String? = null,
    val currentFileBytes: Long = 0L
)
