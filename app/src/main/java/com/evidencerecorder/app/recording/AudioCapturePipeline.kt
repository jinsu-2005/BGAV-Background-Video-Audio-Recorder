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
            channelCount = 1
            channelConfig = AudioFormat.CHANNEL_IN_MONO
            minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, AudioFormat.ENCODING_PCM_16BIT)
        }
        val recordBufSize = minBuf.coerceAtLeast(4096) * 4
        val bytesPerFrame = 2 * channelCount
        val readChunkBytes = (sampleRate / 50) * bytesPerFrame // ~20 ms PCM

        var audioRecord: AudioRecord? = null
        var codec: MediaCodec? = null

        try {
            audioRecord = createAudioRecord(sampleRate, channelConfig, recordBufSize)
            audioRecord.startRecording()
            if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IllegalStateException("Microphone could not start")
            }

            codec = createAacEncoder(sampleRate, channelCount, profile.bitrateBps, readChunkBytes * 2)
            codec.start()

            val pcmBuffer = ByteArray(readChunkBytes)
            val bufferInfo = MediaCodec.BufferInfo()
            val basePtsUs = System.nanoTime() / 1000L
            var totalFramesEncoded = 0L
            var consecutiveSilentChunks = 0
            var interruptedByCall = false
            var lastLevelReportNs = 0L

            while (running.get()) {
                val activeRecord = audioRecord ?: break
                val read = activeRecord.read(pcmBuffer, 0, pcmBuffer.size)
                if (read < 0) {
                    if (!interruptedByCall) {
                        interruptedByCall = true
                        onCallInterruptionChanged(true, "Microphone paused — retrying")
                    }
                    try {
                        activeRecord.stop()
                        activeRecord.release()
                    } catch (_: Exception) {}
                    audioRecord = null
                    Thread.sleep(400L)
                    if (!running.get()) break
                    val recreated = createAudioRecord(sampleRate, channelConfig, recordBufSize)
                    recreated.startRecording()
                    audioRecord = recreated
                    continue
                }

                if (read == 0) continue

                val rmsNormalized = computeNormalizedRms(pcmBuffer, read)
                val nowNs = System.nanoTime()
                if (nowNs - lastLevelReportNs >= 70_000_000L) {
                    lastLevelReportNs = nowNs
                    onAudioLevel(rmsNormalized)
                }

                val inCallMode = audioManager.mode == AudioManager.MODE_IN_CALL ||
                    audioManager.mode == AudioManager.MODE_IN_COMMUNICATION
                if (rmsNormalized == 0f && inCallMode) {
                    consecutiveSilentChunks++
                    if (consecutiveSilentChunks == 25 && !interruptedByCall) {
                        interruptedByCall = true
