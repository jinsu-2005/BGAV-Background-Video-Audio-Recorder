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
                Thread.currentThread().interrupt()
            }
        } else {
            cleanupInternal()
        }
        cameraThread?.quitSafely()
        encoderThread?.quitSafely()
        cameraThread = null
        cameraHandler = null
        encoderThread = null
        encoderHandler = null
    }

    @SuppressLint("MissingPermission")
    private fun openCameraAndEncoder(retryOnInUse: Boolean) {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val targetFacing = if (lensPreference == CameraLensPreference.FRONT) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }

        val cameraId = selectCameraId(cameraManager, targetFacing)
            ?: throw IllegalStateException("No camera found")
        val characteristics = cameraManager.getCameraCharacteristics(cameraId)
        sensorOrientationDegrees = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        computedMp4RotationDegrees = DeviceOrientationTracker.computeMp4OrientationDegrees(
            sensorOrientation = sensorOrientationDegrees,
            isFrontFacing = lensPreference == CameraLensPreference.FRONT,
            deviceClockwiseDegrees = initialDeviceClockwiseDegrees
        )

        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val supportedSizes = map?.getOutputSizes(MediaCodec::class.java)?.toList().orEmpty()
        chosenSize = chooseBestSize(supportedSizes, videoProfile.width, videoProfile.height)
        CameraPreviewHub.updateBufferMetrics(chosenSize.width, chosenSize.height, sensorOrientationDegrees)

        chosenFpsRange = chooseBestFpsRange(
            characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES),
            videoProfile.targetFps
        )

        val encSurface: Surface
        if (mediaCodec == null || encoderInputSurface == null) {
            val (codec, label) = configureVideoEncoder(chosenSize)
            mediaCodec = codec
            activeCodecLabel = label
            encSurface = codec.createInputSurface()
            encoderInputSurface = encSurface
            codec.start()
        } else {
            encSurface = encoderInputSurface!!
        }

        openCameraDeviceOnly(cameraManager, cameraId, encSurface, retryOnInUse)
    }

    @SuppressLint("MissingPermission")
    private fun openCameraDeviceOnly(
        cameraManager: CameraManager,
        cameraId: String,
        encSurface: Surface,
        retryOnInUse: Boolean
    ) {
        cameraOpenDispatched = true
        cameraManager.openCamera(
            cameraId,
            object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    CameraPreviewHub.clearRecordingTransitionFlag()
                    if (!running.get()) {
                        camera.close()
                        return
                    }
                    cameraDevice = camera
                    val st = if (previewEnabledFlag) CameraPreviewHub.currentSurfaceTexture else null
                    if (st != null) {
                        rebuildSessionWithPreview(camera, encSurface, st)
                    } else {
                        rebuildSessionEncoderOnly(camera, encSurface)
                    }
                }

                override fun onClosed(camera: CameraDevice) {
                    cameraClosedLatch.countDown()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    CameraPreviewHub.clearRecordingTransitionFlag()
                    camera.close()
                    cameraDevice = null
                    if (running.get()) {
                        onError("Camera disconnected — continuing audio")
                    }
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                    if (retryOnInUse &&
                        running.get() &&
                        (error == ERROR_CAMERA_IN_USE || error == ERROR_MAX_CAMERAS_IN_USE)
                    ) {
                        cameraHandler?.postDelayed({
                            if (running.get()) {
                                try {
                                    openCameraDeviceOnly(cameraManager, cameraId, encSurface, retryOnInUse = false)
                                } catch (e: Exception) {
                                    CameraPreviewHub.clearRecordingTransitionFlag()
                                    cameraClosedLatch.countDown()
                                    onError("Camera busy: ${e.message}")
                                }
                            } else {
                                cameraClosedLatch.countDown()
                            }
                        }, 260L)
                        return
                    }
                    CameraPreviewHub.clearRecordingTransitionFlag()
                    cameraClosedLatch.countDown()
                    if (running.get()) {
                        onError("Camera error ($error) — continuing audio")
                    }
                }
            },
            cameraHandler
        )
    }

    private fun rebuildSessionEncoderOnly(camera: CameraDevice, encSurface: Surface) {
        closeSessionOnly()
        releasePreviewSurfaceOnly()
        startSessionForSurfaces(camera, listOf(encSurface))
    }

    private fun rebuildSessionWithPreview(
        camera: CameraDevice,
        encSurface: Surface,
        surfaceTexture: SurfaceTexture
    ) {
        closeSessionOnly()
        releasePreviewSurfaceOnly()
        try {
            surfaceTexture.setDefaultBufferSize(chosenSize.width, chosenSize.height)
            val prevSurface = Surface(surfaceTexture)
            activePreviewSurface = prevSurface
            activePreviewTexture = surfaceTexture
            startSessionForSurfaces(camera, listOf(encSurface, prevSurface))
        } catch (_: Exception) {
            releasePreviewSurfaceOnly()
            startSessionForSurfaces(camera, listOf(encSurface))
        }
    }

    private fun startSessionForSurfaces(camera: CameraDevice, surfaces: List<Surface>) {
        val handler = cameraHandler ?: return
        try {
            val outputs = surfaces.map { OutputConfiguration(it) }
            val sessionConfig = SessionConfiguration(
                SessionConfiguration.SESSION_REGULAR,
                outputs,
                Executor { cmd -> handler.post(cmd) },
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (!running.get()) {
                            session.close()
                            return
                        }
                        captureSession = session
                        try {
                            val reqBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                                surfaces.forEach { addTarget(it) }
                                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                                chosenFpsRange?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                            }
                            session.setRepeatingRequest(reqBuilder.build(), null, handler)
                        } catch (e: Exception) {
                            onError("Camera capture request failed: ${e.message}")
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        if (surfaces.size > 1 && running.get()) {
                            encoderInputSurface?.let { enc ->
                                rebuildSessionEncoderOnly(camera, enc)
                            }
                        } else {
                            onError("Camera session configuration failed")
                        }
                    }
                }
            )
            camera.createCaptureSession(sessionConfig)
        } catch (e: Exception) {
            onError("Camera session error: ${e.message}")
        }
    }

    private fun configureVideoEncoder(size: Size): Pair<MediaCodec, String> {
        val capabilities = CodecCapabilityInspector.inspect()
        val preferHevc = codecPreference == VideoCodecPreference.HEVC_H265 && capabilities.hasHardwareHevc
