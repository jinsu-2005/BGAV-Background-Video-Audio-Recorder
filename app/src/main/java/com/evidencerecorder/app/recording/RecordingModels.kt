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
    val preferredVideoMime: String,
