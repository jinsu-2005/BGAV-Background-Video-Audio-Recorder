package com.evidencerecorder.app.recording

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Process
import com.evidencerecorder.app.config.AudioProfile
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Continuous low-overhead AudioRecord -> AAC-LC MediaCodec capture loop.
 * Supports mono (24k/48k/96k) and stereo (160k Studio HD) profiles cleanly.
 */
class AudioCapturePipeline(
    private val context: Context,
    private val profile: AudioProfile,
    private val onFormatReady: (MediaFormat) -> Unit,
    private val onEncodedSample: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
    private val onAudioLevel: (Float) -> Unit,
    private val onCallInterruptionChanged: (Boolean, String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private var captureThread: Thread? = null

    @Volatile
    var cachedOutputFormat: MediaFormat? = null
        private set

    fun start() {
        if (!running.compareAndSet(false, true)) return
        captureThread = Thread(::runLoop, "RecorderAudioCapture").apply { start() }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        try {
            captureThread?.join(2_500L)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            captureThread = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun runLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val sampleRate = profile.sampleRateHz
        var channelCount = profile.channelCount
        var channelConfig = if (channelCount == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO

        var minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0 && channelCount == 2) {
            // Cleanly fall back to mono if a device HAL rejects stereo mic capture
