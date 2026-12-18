/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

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
    private var activeSurfaces: List<Surface> = emptyList()
    private var cameraCharacteristics: CameraCharacteristics? = null
    private var chosenSize: Size = Size(1920, 1080)
    private var chosenFpsRange: Range<Int>? = null

    @Volatile
    private var activeZoomRatio: Float = CameraPreviewHub.zoomState.value.currentZoom

    private val zoomPostPending = AtomicBoolean(false)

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
                CameraPreviewHub.setActiveRecordingZoomApplier { z -> setZoomRatio(z) }
            } catch (e: Exception) {
                running.set(false)
                CameraPreviewHub.setActiveRecordingZoomApplier(null)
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

    fun setZoomRatio(zoom: Float) {
        activeZoomRatio = zoom
        val handler = cameraHandler ?: return
        if (!running.get()) return
        if (zoomPostPending.compareAndSet(false, true)) {
            handler.post {
                zoomPostPending.set(false)
                if (!running.get()) return@post
                val cam = cameraDevice ?: return@post
                val session = captureSession ?: return@post
                if (activeSurfaces.isEmpty()) return@post
                applyRepeatingRecordRequest(cam, session, activeSurfaces, handler)
            }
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
        CameraPreviewHub.setActiveRecordingZoomApplier(null)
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
        cameraCharacteristics = characteristics
        sensorOrientationDegrees = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val (minZ, maxZ) = CameraZoomApplier.readZoomRange(characteristics)
        CameraPreviewHub.updateZoomBounds(minZ, maxZ, activeZoomRatio)
        activeZoomRatio = activeZoomRatio.coerceIn(minZ, maxZ)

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
                        activeSurfaces = surfaces
                        applyRepeatingRecordRequest(camera, session, surfaces, handler)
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

    private fun applyRepeatingRecordRequest(
        camera: CameraDevice,
        session: CameraCaptureSession,
        surfaces: List<Surface>,
        handler: Handler
    ) {
        try {
            val reqBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                surfaces.forEach { addTarget(it) }
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                chosenFpsRange?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                CameraZoomApplier.applyZoom(this, cameraCharacteristics, activeZoomRatio)
            }
            session.setRepeatingRequest(reqBuilder.build(), null, handler)
        } catch (e: Exception) {
            onError("Camera capture request failed: ${e.message}")
        }
    }

    private fun configureVideoEncoder(size: Size): Pair<MediaCodec, String> {
        val capabilities = CodecCapabilityInspector.inspect()
        val preferHevc = codecPreference == VideoCodecPreference.HEVC_H265 && capabilities.hasHardwareHevc

        val candidates = buildList {
            if (preferHevc) {
                add(
                    Triple(
                        capabilities.hevcEncoderName,
                        MediaFormat.MIMETYPE_VIDEO_HEVC,
                        "HEVC ${size.width}x${size.height}@${videoProfile.targetFps}fps"
                    )
                )
            }
            add(
                Triple(
                    capabilities.avcEncoderName,
                    MediaFormat.MIMETYPE_VIDEO_AVC,
                    "H.264 ${size.width}x${size.height}@${videoProfile.targetFps}fps"
                )
            )
            if (!preferHevc && capabilities.hasHardwareHevc) {
                add(
                    Triple(
                        capabilities.hevcEncoderName,
                        MediaFormat.MIMETYPE_VIDEO_HEVC,
                        "HEVC ${size.width}x${size.height}@${videoProfile.targetFps}fps"
                    )
                )
            }
        }

        var lastError: Exception? = null
        for ((preferredCodecName, mime, label) in candidates) {
            val targetBitrate = if (mime == MediaFormat.MIMETYPE_VIDEO_HEVC) {
                videoProfile.hevcBitrateBps
            } else {
                videoProfile.avcBitrateBps
            }
            for (useEfficiencyProfile in listOf(true, false)) {
                var codec: MediaCodec? = null
                try {
                    val format = MediaFormat.createVideoFormat(mime, size.width, size.height).apply {
                        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                        setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)
                        setInteger(MediaFormat.KEY_FRAME_RATE, videoProfile.targetFps)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                        if (videoProfile.targetFps <= 15) {
                            setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, videoProfile.targetFps.toFloat())
                        }
                        if (useEfficiencyProfile) {
                            // Low-heat background priority + VBR + Main/High hardware compression profile
                            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                            setInteger(MediaFormat.KEY_PRIORITY, 1)
                            setInteger(MediaFormat.KEY_OPERATING_RATE, videoProfile.targetFps)
                            if (mime == MediaFormat.MIMETYPE_VIDEO_HEVC) {
                                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.HEVCProfileMain)
                            } else {
                                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                            }
                        }
                    }

                    codec = if (preferredCodecName != null) {
                        try {
                            MediaCodec.createByCodecName(preferredCodecName)
                        } catch (_: Exception) {
                            MediaCodec.createEncoderByType(mime)
                        }
                    } else {
                        MediaCodec.createEncoderByType(mime)
                    }

                    codec.setCallback(
                        object : MediaCodec.Callback() {
                            override fun onInputBufferAvailable(codec: MediaCodec, index: Int) = Unit

                            override fun onOutputBufferAvailable(
                                codec: MediaCodec,
                                index: Int,
                                info: MediaCodec.BufferInfo
                            ) {
                                try {
                                    val buf = codec.getOutputBuffer(index)
                                    val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                                    if (running.get() && buf != null && info.size > 0 && !isConfig) {
                                        buf.position(info.offset)
                                        buf.limit(info.offset + info.size)
                                        onEncodedSample(buf, info)
                                    }
                                } finally {
                                    try {
                                        codec.releaseOutputBuffer(index, false)
                                    } catch (_: Exception) {
                                    }
                                }
                            }

                            override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
                                if (running.get()) {
                                    onError("Video encoder error: ${e.message}")
                                }
                            }

                            override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
                                cachedOutputFormat = format
                                computedMp4RotationDegrees = DeviceOrientationTracker.computeMp4OrientationDegrees(
                                    sensorOrientation = sensorOrientationDegrees,
                                    isFrontFacing = lensPreference == CameraLensPreference.FRONT,
                                    deviceClockwiseDegrees = DeviceOrientationTracker.latestClockwiseDegrees
                                )
                                onFormatReady(format, label, computedMp4RotationDegrees)
                            }
                        },
                        encoderHandler
                    )
                    codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    return codec to label
                } catch (e: Exception) {
                    lastError = e
                    try {
                        codec?.release()
                    } catch (_: Exception) {
                    }
                }
            }
        }
        throw IllegalStateException("No compatible video encoder found", lastError)
    }

    private fun selectCameraId(manager: CameraManager, preferredFacing: Int): String? {
        var fallback: String? = null
        for (id in manager.cameraIdList) {
            val facing = manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
            if (facing == preferredFacing) return id
            if (fallback == null) fallback = id
        }
        return fallback
    }

    private fun chooseBestSize(supported: List<Size>, targetW: Int, targetH: Int): Size {
        if (supported.isEmpty()) return Size(targetW, targetH)
        // Prefer exact match first (e.g. true 1920x1080, 1280x720, 3840x2160)
        supported.firstOrNull { it.width == targetW && it.height == targetH }?.let { return it }

        val targetAspect = targetW.toFloat() / targetH.toFloat()
        val maxW = maxOf(targetW, 1920)
        val maxH = maxOf(targetH, 1080)
        // Allow % 8 alignment so 1080p (1080 % 8 == 0, unlike % 16!) is NEVER rejected
        return supported
            .filter { it.width % 8 == 0 && it.height % 8 == 0 && it.width <= maxW && it.height <= maxH }
            .minByOrNull { s ->
                val aspectPenalty = abs((s.width.toFloat() / s.height.toFloat()) - targetAspect) * 2000f
                abs(s.width - targetW) + abs(s.height - targetH) + aspectPenalty.toInt()
            }
            ?: Size(1280, 720)
    }

    private fun chooseBestFpsRange(ranges: Array<Range<Int>>?, targetFps: Int): Range<Int>? {
        if (ranges.isNullOrEmpty()) return null
        return if (targetFps <= 10) {
            ranges.minWithOrNull(compareBy<Range<Int>> { it.upper }.thenBy { it.lower })
        } else {
            ranges.filter { it.upper >= targetFps }
                .minByOrNull { abs(it.upper - targetFps) + abs(it.lower - targetFps) }
                ?: ranges.minByOrNull { abs(it.upper - targetFps) }
        }
    }

    private fun closeSessionOnly() {
        try {
            captureSession?.stopRepeating()
        } catch (_: Exception) {
        }
        try {
            captureSession?.close()
        } catch (_: Exception) {
        }
        captureSession = null
    }

    private fun releasePreviewSurfaceOnly() {
        try {
            activePreviewSurface?.release()
        } catch (_: Exception) {
        }
        activePreviewSurface = null
        activePreviewTexture = null
    }

    private fun cleanupInternal() {
        closeSessionOnly()
        releasePreviewSurfaceOnly()

        val cam = cameraDevice
        cameraDevice = null
        if (cam != null) {
            try {
                cam.close()
            } catch (_: Exception) {
                cameraClosedLatch.countDown()
            }
        } else if (!cameraOpenDispatched) {
            cameraClosedLatch.countDown()
        }

        try {
            mediaCodec?.signalEndOfInputStream()
        } catch (_: Exception) {
        }
        try {
            mediaCodec?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaCodec?.release()
        } catch (_: Exception) {
        }
        mediaCodec = null

        try {
            encoderInputSurface?.release()
        } catch (_: Exception) {
        }
        encoderInputSurface = null
    }
}
