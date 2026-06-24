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
