package com.evidencerecorder.app.recording

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat

object CodecCapabilityInspector {

    fun inspect(): EncoderCapabilityReport {
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        val hwHevc = findHardwareEncoder(codecs, MediaFormat.MIMETYPE_VIDEO_HEVC)
        val hwAvc = findHardwareEncoder(codecs, MediaFormat.MIMETYPE_VIDEO_AVC)

        val preferredMime = when {
            hwHevc != null -> MediaFormat.MIMETYPE_VIDEO_HEVC
            hwAvc != null -> MediaFormat.MIMETYPE_VIDEO_AVC
            else -> MediaFormat.MIMETYPE_VIDEO_AVC
        }
        val preferredLabel = when {
            hwHevc != null -> "HEVC / H.265 (Hardware: ${hwHevc.name})"
            hwAvc != null -> "AVC / H.264 (Hardware: ${hwAvc.name})"
            else -> "AVC / H.264 (Software fallback)"
