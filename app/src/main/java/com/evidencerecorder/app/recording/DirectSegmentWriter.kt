/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.recording

import android.media.MediaCodec
import android.media.MediaFormat
import androidx.media3.common.C
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.container.Mp4OrientationData
import androidx.media3.muxer.BufferInfo as Media3BufferInfo
import androidx.media3.muxer.FragmentedMp4Muxer
import com.evidencerecorder.app.data.RecordingOutputTarget
import java.io.BufferedOutputStream
import java.io.File
import java.io.FilterOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels

data class ClosedDirectFileMetrics(
    val target: RecordingOutputTarget,
    val outputFile: File?,
    val isVideo: Boolean,
    val bytesWritten: Long,
    val sampleCount: Long
)

/**
 * Ultra-low-RAM direct crash-resilient fMP4 writer.
 * Streams MediaCodec samples straight through Media3 FragmentedMp4Muxer (2-second fragments)
 * directly into `<BaseFolder>/<YYYY-MM-DD>/Audio/AUD_*.m4a` or `.../Video/VID_*.mp4`
 * while stamping ISO-BMFF `Mp4OrientationData` so portrait & landscape videos play upright everywhere.
 */
class DirectSegmentWriter(
    val target: RecordingOutputTarget,
    val expectsVideoTrack: Boolean
) {
    constructor(outputFile: File, expectsVideoTrack: Boolean) : this(
        target = RecordingOutputTarget.forFile(outputFile, expectsVideoTrack),
        expectsVideoTrack = expectsVideoTrack
    )

    private val muxerLock = Any()

    private val rawOut: OutputStream = target.openStream()
    private val countingOut = CountingOutputStream(BufferedOutputStream(rawOut, 65_536))
    private val muxer = FragmentedMp4Muxer.Builder(Channels.newChannel(countingOut))
        .setFragmentDurationMs(2_000L)
        .setSampleCopyingEnabled(true)
        .build()

    private var audioTrackId: Int = -1
    private var videoTrackId: Int = -1
    private var segmentBasePtsUs: Long = -1L
    private var lastAudioPtsUs: Long = -1L
    private var lastVideoPtsUs: Long = -1L
    private var sawFirstVideoKeyFrame: Boolean = !expectsVideoTrack
    private var sampleCount: Long = 0L
    private var lastFlushWallMs: Long = System.currentTimeMillis()
    private var closed: Boolean = false

    fun configureAudioTrack(audioMediaFormat: MediaFormat) {
        synchronized(muxerLock) {
            if (closed || audioTrackId >= 0) return
            val format = MediaFormatUtil.createFormatFromMediaFormat(audioMediaFormat)
            audioTrackId = muxer.addTrack(format)
        }
    }

    fun configureVideoTrack(videoMediaFormat: MediaFormat, rotationDegrees: Int) {
        synchronized(muxerLock) {
            if (closed || !expectsVideoTrack || videoTrackId >= 0) return
            val validRotation = when (((rotationDegrees % 360) + 360) % 360) {
                90 -> 90
                180 -> 180
                270 -> 270
                else -> 0
            }
            // Critical for FragmentedMp4Muxer: MetadataCollector writes tkhd rotation matrix from Mp4OrientationData!
            muxer.addMetadataEntry(Mp4OrientationData(validRotation))
            val rotatedFormat = MediaFormatUtil.createFormatFromMediaFormat(videoMediaFormat)
                .buildUpon()
                .setRotationDegrees(validRotation)
                .build()
            videoTrackId = muxer.addTrack(rotatedFormat)
        }
    }

    fun writeAudioSample(data: ByteBuffer, codecInfo: MediaCodec.BufferInfo) {
        synchronized(muxerLock) {
            if (closed || audioTrackId < 0) return
            if (expectsVideoTrack && (videoTrackId < 0 || !sawFirstVideoKeyFrame)) return

            if (segmentBasePtsUs < 0L) {
                segmentBasePtsUs = codecInfo.presentationTimeUs
            }
            val rawRel = (codecInfo.presentationTimeUs - segmentBasePtsUs).coerceAtLeast(0L)
            val monotonicPts = if (lastAudioPtsUs >= 0L && rawRel <= lastAudioPtsUs) {
                lastAudioPtsUs + 1_000L
            } else {
                rawRel
            }
            lastAudioPtsUs = monotonicPts

            val copySlice = data.slice()
            val media3Info = Media3BufferInfo(
                monotonicPts,
                copySlice.remaining(),
                C.BUFFER_FLAG_KEY_FRAME
            )
            muxer.writeSampleData(audioTrackId, copySlice, media3Info)
            sampleCount++

            val nowMs = System.currentTimeMillis()
            if (!expectsVideoTrack && nowMs - lastFlushWallMs >= 2_000L) {
                lastFlushWallMs = nowMs
                countingOut.flush()
            }
        }
    }

    fun writeVideoSample(data: ByteBuffer, codecInfo: MediaCodec.BufferInfo) {
        synchronized(muxerLock) {
            if (closed || !expectsVideoTrack || videoTrackId < 0) return
            val isKeyFrame = (codecInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
            if (!sawFirstVideoKeyFrame) {
                if (!isKeyFrame) return
                sawFirstVideoKeyFrame = true
                segmentBasePtsUs = codecInfo.presentationTimeUs
            }

            val rawRel = (codecInfo.presentationTimeUs - segmentBasePtsUs).coerceAtLeast(0L)
            val monotonicPts = if (lastVideoPtsUs >= 0L && rawRel <= lastVideoPtsUs) {
                lastVideoPtsUs + 1_000L
            } else {
                rawRel
            }
            lastVideoPtsUs = monotonicPts

            val flags = if (isKeyFrame) C.BUFFER_FLAG_KEY_FRAME else 0
            val copySlice = data.slice()
            val media3Info = Media3BufferInfo(
                monotonicPts,
                copySlice.remaining(),
                flags
            )
            muxer.writeSampleData(videoTrackId, copySlice, media3Info)
            sampleCount++

            if (isKeyFrame) {
                lastFlushWallMs = System.currentTimeMillis()
                countingOut.flush()
            }
        }
    }

    fun currentBytesWritten(): Long = countingOut.bytesWritten

    fun closeAndCollectMetrics(): ClosedDirectFileMetrics {
        synchronized(muxerLock) {
            if (!closed) {
                closed = true
                try {
                    if (sampleCount > 0L) {
                        muxer.close()
                    }
                } catch (_: Exception) {
                } finally {
                    try {
                        countingOut.flush()
                        countingOut.close()
                    } catch (_: Exception) {
                    }
                    target.syncDescriptor()
                }
                if (sampleCount > 0L) {
                    val lastPtsUs = maxOf(lastAudioPtsUs, lastVideoPtsUs).coerceAtLeast(0L)
                    val frameTailUs = if (expectsVideoTrack) 33_333L else 21_333L
                    val totalDurationUs = (lastPtsUs + frameTailUs).coerceAtLeast(100_000L)
                    target.patchDurationUs(totalDurationUs)
                }
            }
            val direct = target.directFile
            val finalBytes = if (direct != null && direct.exists()) {
                direct.length()
            } else {
                countingOut.bytesWritten
            }
            return ClosedDirectFileMetrics(
                target = target,
                outputFile = direct,
                isVideo = expectsVideoTrack,
                bytesWritten = finalBytes,
                sampleCount = sampleCount
            )
        }
    }

    private class CountingOutputStream(out: OutputStream) : FilterOutputStream(out) {
        @Volatile
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            bytesWritten += 1L
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len <= 0) return
            out.write(b, off, len)
            bytesWritten += len.toLong()
        }
    }
}
