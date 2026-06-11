package com.evidencerecorder.app.recording

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Surface
import com.evidencerecorder.app.config.CameraLensPreference
import com.evidencerecorder.app.config.VideoCodecPreference
import com.evidencerecorder.app.config.VideoQualityProfile
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Hardware Camera2 -> HEVC/AVC MediaCodec pipeline with dynamic live TextureView preview support,
 * physical orientation compensation, and deterministic `onClosed` HAL release synchronization.
 */
class VideoCapturePipeline(
    private val context: Context,
    private val videoProfile: VideoQualityProfile,
    private val codecPreference: VideoCodecPreference,
    private val lensPreference: CameraLensPreference,
    private val allowPreview: Boolean,
    private val initialDeviceClockwiseDegrees: Int = 0,
    private val onFormatReady: (MediaFormat, codecLabel: String, rotationDegrees: Int) -> Unit,
    private val onEncodedSample: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
    private val onError: (String) -> Unit
) : CameraPreviewHub.ActivePipelinePreviewListener {

    private val running = AtomicBoolean(false)
    private val cameraClosedLatch = CountDownLatch(1)

    @Volatile
    private var cameraOpenDispatched = false

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var encoderThread: HandlerThread? = null
    private var encoderHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var mediaCodec: MediaCodec? = null
    private var encoderInputSurface: Surface? = null
    private var activePreviewSurface: Surface? = null
    private var activePreviewTexture: SurfaceTexture? = null
    private var chosenSize: Size = Size(1280, 720)
    private var chosenFpsRange: Range<Int>? = null

    @Volatile
    var cachedOutputFormat: MediaFormat? = null
        private set

    @Volatile
    var activeCodecLabel: String = "HEVC"
        private set

    @Volatile
    var sensorOrientationDegrees: Int = 90
        private set

    @Volatile
    var computedMp4RotationDegrees: Int = 90
        private set

    @Volatile
    private var previewEnabledFlag: Boolean = allowPreview

    @SuppressLint("MissingPermission")
    fun start() {
        if (!running.compareAndSet(false, true)) return

        // Synchronously await standby camera HAL close before opening recording Camera2 session
        CameraPreviewHub.prepareForRecordingStartSync()

        val camThread = HandlerThread("RecorderCamera2Thread").apply { start() }
        val encThread = HandlerThread("RecorderVideoEncThread").apply { start() }
        cameraThread = camThread
        cameraHandler = Handler(camThread.looper)
        encoderThread = encThread
        encoderHandler = Handler(encThread.looper)

        cameraHandler?.post {
            try {
                openCameraAndEncoder(retryOnInUse = true)
                CameraPreviewHub.setActiveRecordingListener(this)
            } catch (e: Exception) {
                running.set(false)
                CameraPreviewHub.clearRecordingTransitionFlag()
                onError("Video startup failed: ${e.message}")
                cleanupInternal()
            }
        }
    }

    fun setPreviewEnabled(enabled: Boolean) {
        previewEnabledFlag = enabled
        val handler = cameraHandler ?: return
        if (!running.get()) return
        handler.post {
            if (!running.get()) return@post
            val cam = cameraDevice ?: return@post
            val encSurface = encoderInputSurface ?: return@post
            if (enabled) {
                val st = CameraPreviewHub.currentSurfaceTexture
                if (st != null && activePreviewTexture !== st) {
                    rebuildSessionWithPreview(cam, encSurface, st)
                }
            } else if (activePreviewSurface != null) {
                rebuildSessionEncoderOnly(cam, encSurface)
            }
        }
    }

    override fun onPreviewSurfaceAvailable(surfaceTexture: SurfaceTexture) {
        val handler = cameraHandler ?: return
        if (!running.get() || !previewEnabledFlag) return
        handler.post {
            if (!running.get() || !previewEnabledFlag) return@post
            val cam = cameraDevice ?: return@post
            val encSurface = encoderInputSurface ?: return@post
            if (activePreviewTexture !== surfaceTexture) {
                rebuildSessionWithPreview(cam, encSurface, surfaceTexture)
            }
        }
    }

    override fun onPreviewSurfaceDetachingSync(surfaceTexture: SurfaceTexture) {
        val handler = cameraHandler ?: return
        if (!running.get()) return
        val latch = CountDownLatch(1)
        handler.post {
            try {
                if (running.get() && activePreviewTexture === surfaceTexture) {
                    val cam = cameraDevice
                    val encSurface = encoderInputSurface
                    if (cam != null && encSurface != null) {
                        rebuildSessionEncoderOnly(cam, encSurface)
                    } else {
                        releasePreviewSurfaceOnly()
                    }
                }
            } finally {
                latch.countDown()
            }
        }
        try {
            latch.await(500L, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    fun requestImmediateKeyFrame() {
        val codec = mediaCodec ?: return
        if (!running.get()) return
        try {
            codec.setParameters(Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            })
        } catch (_: Exception) {
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        CameraPreviewHub.setActiveRecordingListener(null)
        CameraPreviewHub.clearRecordingTransitionFlag()
        val handler = cameraHandler
        if (handler != null) {
            val latch = CountDownLatch(1)
            handler.post {
                try {
                    cleanupInternal()
                } finally {
                    latch.countDown()
                }
            }
            try {
                latch.await(2_500L, TimeUnit.MILLISECONDS)
                if (cameraOpenDispatched) {
                    cameraClosedLatch.await(1_500L, TimeUnit.MILLISECONDS)
                }
            } catch (_: InterruptedException) {
