/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.recording

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat

object CodecCapabilityInspector {

    private const val MIME_VIDEO_AV1 = "video/av01"

    fun inspect(): EncoderCapabilityReport {
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        val hwHevc = findHardwareEncoder(codecs, MediaFormat.MIMETYPE_VIDEO_HEVC)
        val hwAvc = findHardwareEncoder(codecs, MediaFormat.MIMETYPE_VIDEO_AVC)
        val hwAv1 = findHardwareEncoder(codecs, MIME_VIDEO_AV1)

        val preferredMime = when {
            hwHevc != null -> MediaFormat.MIMETYPE_VIDEO_HEVC
            hwAvc != null -> MediaFormat.MIMETYPE_VIDEO_AVC
            else -> MediaFormat.MIMETYPE_VIDEO_AVC
        }
        val preferredLabel = when {
            hwHevc != null -> "HEVC / H.265 (${hwHevc.name})"
            hwAvc != null -> "H.264 / AVC (${hwAvc.name})"
            else -> "H.264 (Software fallback)"
        }

        return EncoderCapabilityReport(
            hasHardwareHevc = hwHevc != null,
            hevcEncoderName = hwHevc?.name,
            hasHardwareAvc = hwAvc != null,
            avcEncoderName = hwAvc?.name,
            hasHardwareAv1 = hwAv1 != null,
            av1EncoderName = hwAv1?.name,
            preferredVideoMime = preferredMime,
            preferredVideoLabel = preferredLabel
        )
    }

    private fun findHardwareEncoder(
        codecs: Array<MediaCodecInfo>,
        mimeType: String
    ): MediaCodecInfo? {
        return codecs.firstOrNull { info ->
            if (!info.isEncoder) return@firstOrNull false
            if (info.isSoftwareOnly) return@firstOrNull false
            info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }
        }
    }
}
