/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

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
                        onCallInterruptionChanged(true, "Call active — Android paused mic")
                    }
                } else {
                    consecutiveSilentChunks = 0
                    if (interruptedByCall && rmsNormalized > 0.001f) {
                        interruptedByCall = false
                        onCallInterruptionChanged(false, "")
                    }
                }

                val ptsUs = basePtsUs + (totalFramesEncoded * 1_000_000L) / sampleRate
                totalFramesEncoded += (read / bytesPerFrame).toLong()

                val inputIndex = codec.dequeueInputBuffer(10_000L)
                if (inputIndex >= 0) {
                    val inputBuffer = codec.getInputBuffer(inputIndex)
                    if (inputBuffer != null) {
                        inputBuffer.clear()
                        val toPut = minOf(read, inputBuffer.capacity())
                        inputBuffer.put(pcmBuffer, 0, toPut)
                        codec.queueInputBuffer(inputIndex, 0, toPut, ptsUs, 0)
                    }
                }

                drainEncoder(codec, bufferInfo, endOfStream = false)
            }

            val eosIndex = codec.dequeueInputBuffer(10_000L)
            if (eosIndex >= 0) {
                val ptsUs = basePtsUs + (totalFramesEncoded * 1_000_000L) / sampleRate
                codec.queueInputBuffer(eosIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                drainEncoder(codec, bufferInfo, endOfStream = true)
            }
        } catch (e: Exception) {
            if (running.get()) {
                onError("Audio error: ${e.message}")
            }
        } finally {
            onAudioLevel(0f)
            try { audioRecord?.stop() } catch (_: Exception) {}
            try { audioRecord?.release() } catch (_: Exception) {}
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            running.set(false)
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(sampleRate: Int, channelConfig: Int, bufferSize: Int): AudioRecord {
        return AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            channelConfig,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )
    }

    private fun createAacEncoder(
        sampleRate: Int,
        channelCount: Int,
        bitrateBps: Int,
        maxInputSize: Int
    ): MediaCodec {
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            sampleRate,
            channelCount
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxInputSize.coerceAtLeast(16_384))
        }
        return MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
            configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
    }

    private fun drainEncoder(
        codec: MediaCodec,
        info: MediaCodec.BufferInfo,
        endOfStream: Boolean
    ) {
        val timeoutUs = if (endOfStream) 10_000L else 0L
        var eosLoops = 0
        while (true) {
            val outIndex = codec.dequeueOutputBuffer(info, timeoutUs)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream || ++eosLoops >= 10) return
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val outFmt = codec.outputFormat
                    cachedOutputFormat = outFmt
                    onFormatReady(outFmt)
                }
                outIndex >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIndex)
                    val isCodecConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (outBuf != null && info.size > 0 && !isCodecConfig) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        onEncodedSample(outBuf, info)
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
            }
        }
    }

    private fun computeNormalizedRms(pcm: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sumSq = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < length) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val norm = sample / 32768.0
            sumSq += norm * norm
            samples++
            i += 2
        }
        if (samples == 0) return 0f
        return (sqrt(sumSq / samples).toFloat() * 3.5f).coerceIn(0f, 1f)
    }
}
