/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.recording

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import com.evidencerecorder.app.config.CameraLensPreference
import com.evidencerecorder.app.config.VideoQualityProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

data class PreviewBufferMetrics(
    val bufferWidth: Int = 1920,
    val bufferHeight: Int = 1080,
    val sensorOrientation: Int = 90
)

data class CameraZoomState(
    val minZoom: Float = 1f,
    val maxZoom: Float = 4f,
    val currentZoom: Float = 1f
)

/**
 * Shared Camera2 zoom request applier supporting API 30+ `CONTROL_ZOOM_RATIO`
 * (including ultrawide < 1.0x) and API 29 `SCALER_CROP_REGION` fallback.
 */
internal object CameraZoomApplier {
    fun readZoomRange(characteristics: CameraCharacteristics): Pair<Float, Float> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val range = characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            if (range != null) {
                return range.lower.coerceAtLeast(0.5f) to range.upper.coerceIn(1f, 10f)
            }
        }
        val maxDigital = (characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f)
            .coerceIn(1f, 8f)
        return 1f to maxDigital
    }

    fun applyZoom(
        builder: CaptureRequest.Builder,
        characteristics: CameraCharacteristics?,
        zoomRatio: Float
    ) {
        if (characteristics == null) return
        val (minZ, maxZ) = readZoomRange(characteristics)
        val clamped = zoomRatio.coerceIn(minZ, maxZ)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, clamped)
        } else {
            val activeArray = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
            val ratio = clamped.coerceAtLeast(1f)
            val cropW = (activeArray.width() / ratio).toInt().coerceAtLeast(1)
            val cropH = (activeArray.height() / ratio).toInt().coerceAtLeast(1)
            val left = (activeArray.width() - cropW) / 2
            val top = (activeArray.height() - cropH) / 2
            builder.set(
                CaptureRequest.SCALER_CROP_REGION,
                Rect(left, top, left + cropW, top + cropH)
            )
        }
    }
}

/**
 * Single-owner Camera2 preview & HAL handoff coordinator:
 *  1) Standby live viewfinder preview (with live pinch/chip zoom before tapping Record)
 *  2) Active VideoCapturePipeline recording preview (with seamless detach when Hide Preview
 *     is tapped or the app moves to background so hardware MediaCodec never drops frames).
 */
object CameraPreviewHub {

    interface ActivePipelinePreviewListener {
        fun onPreviewSurfaceAvailable(surfaceTexture: SurfaceTexture)
        fun onPreviewSurfaceDetachingSync(surfaceTexture: SurfaceTexture)
    }

    private val lock = Any()

    @Volatile
    var currentSurfaceTexture: SurfaceTexture? = null
        private set

    @Volatile
    private var activeRecordingListener: ActivePipelinePreviewListener? = null

    @Volatile
    private var activeRecordingZoomApplier: ((Float) -> Unit)? = null

    @Volatile
    private var standbyController: StandbyCameraPreviewController? = null

    @Volatile
    var isRecordingTransitionInFlight: Boolean = false
        private set

    private val _bufferMetrics = MutableStateFlow(PreviewBufferMetrics())
    val bufferMetrics: StateFlow<PreviewBufferMetrics> = _bufferMetrics.asStateFlow()

    private val _zoomState = MutableStateFlow(CameraZoomState())
    val zoomState: StateFlow<CameraZoomState> = _zoomState.asStateFlow()

    fun updateBufferMetrics(width: Int, height: Int, sensorOrientation: Int) {
        _bufferMetrics.value = PreviewBufferMetrics(width, height, sensorOrientation)
    }

    fun updateZoomBounds(minZoom: Float, maxZoom: Float, preserveZoom: Float? = null) {
        val current = preserveZoom ?: _zoomState.value.currentZoom
        val clamped = current.coerceIn(minZoom, maxZoom)
        _zoomState.value = CameraZoomState(minZoom = minZoom, maxZoom = maxZoom, currentZoom = clamped)
    }

    fun setActiveRecordingZoomApplier(applier: ((Float) -> Unit)?) {
        activeRecordingZoomApplier = applier
    }

    fun setZoomRatio(zoom: Float): Float {
        val cur = _zoomState.value
        val clamped = zoom.coerceIn(cur.minZoom, cur.maxZoom)
        _zoomState.value = cur.copy(currentZoom = clamped)
        standbyController?.setZoomRatio(clamped)
        activeRecordingZoomApplier?.invoke(clamped)
        return clamped
    }

    fun resetZoomToDefault() {
        val cur = _zoomState.value
        val target = 1f.coerceIn(cur.minZoom, cur.maxZoom)
        _zoomState.value = cur.copy(currentZoom = target)
        standbyController?.setZoomRatio(target)
        activeRecordingZoomApplier?.invoke(target)
    }

    fun prepareForRecordingStartSync() {
        isRecordingTransitionInFlight = true
        stopStandbyPreviewSync()
    }

    fun clearRecordingTransitionFlag() {
        isRecordingTransitionInFlight = false
    }

    fun setActiveRecordingListener(listener: ActivePipelinePreviewListener?) {
        synchronized(lock) {
            activeRecordingListener = listener
            val st = currentSurfaceTexture
            if (listener != null && st != null) {
                listener.onPreviewSurfaceAvailable(st)
            }
        }
    }

    fun attachUiSurfaceTexture(surfaceTexture: SurfaceTexture) {
        synchronized(lock) {
            currentSurfaceTexture = surfaceTexture
            activeRecordingListener?.onPreviewSurfaceAvailable(surfaceTexture)
        }
    }

    fun detachUiSurfaceTextureSync(surfaceTexture: SurfaceTexture) {
        val listener: ActivePipelinePreviewListener?
        synchronized(lock) {
            if (currentSurfaceTexture === surfaceTexture) {
                currentSurfaceTexture = null
            }
            listener = activeRecordingListener
        }
        listener?.onPreviewSurfaceDetachingSync(surfaceTexture)
        stopStandbyPreviewSync()
    }

    fun startOrRestartStandbyPreview(
        context: Context,
        lens: CameraLensPreference,
        surfaceTexture: SurfaceTexture,
        targetProfile: VideoQualityProfile = VideoQualityProfile.FULL_1080P_30FPS
    ) {
        if (isRecordingTransitionInFlight || EvidenceRecordingService.liveState.value.isRecording) return
        stopStandbyPreviewSync()
        synchronized(lock) {
            if (isRecordingTransitionInFlight ||
                activeRecordingListener != null ||
                EvidenceRecordingService.liveState.value.isRecording
            ) {
                return
            }
            val controller = StandbyCameraPreviewController(
                context = context.applicationContext,
                lens = lens,
                surfaceTexture = surfaceTexture,
                targetProfile = targetProfile,
                initialZoomRatio = _zoomState.value.currentZoom
            )
            standbyController = controller
            controller.start()
        }
    }

    fun stopStandbyPreviewSync() {
        val toStop = synchronized(lock) {
            val c = standbyController
            standbyController = null
            c
        }
        toStop?.stopSync()
    }
}

private class StandbyCameraPreviewController(
    private val context: Context,
    private val lens: CameraLensPreference,
    private val surfaceTexture: SurfaceTexture,
    private val targetProfile: VideoQualityProfile,
    initialZoomRatio: Float
) {
    @Volatile
    private var closed = false

    @Volatile
    private var cameraOpenDispatched = false

    @Volatile
    private var activeZoomRatio: Float = initialZoomRatio

    private val zoomPostPending = AtomicBoolean(false)

    private val cameraClosedLatch = CountDownLatch(1)

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var cameraChars: CameraCharacteristics? = null

    fun setZoomRatio(zoom: Float) {
        activeZoomRatio = zoom
        val h = handler ?: return
        if (closed) return
        if (zoomPostPending.compareAndSet(false, true)) {
            h.post {
                zoomPostPending.set(false)
                if (closed) return@post
                val cam = cameraDevice ?: return@post
                val session = captureSession ?: return@post
                val surf = previewSurface ?: return@post
                applyRepeatingPreviewRequest(cam, session, surf, h)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val t = HandlerThread("StandbyPreviewThread").apply { start() }
        thread = t
        val h = Handler(t.looper)
        handler = h

        h.post {
            if (closed) {
                cameraClosedLatch.countDown()
                return@post
            }
            try {
                val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val targetFacing = if (lens == CameraLensPreference.FRONT) {
                    CameraCharacteristics.LENS_FACING_FRONT
                } else {
                    CameraCharacteristics.LENS_FACING_BACK
                }
                val cameraId = manager.cameraIdList.firstOrNull { id ->
                    manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == targetFacing
                } ?: manager.cameraIdList.firstOrNull()
                if (cameraId == null) {
                    cameraClosedLatch.countDown()
                    return@post
                }

                val chars = manager.getCameraCharacteristics(cameraId)
                cameraChars = chars
                val orientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
                val (minZ, maxZ) = CameraZoomApplier.readZoomRange(chars)
                CameraPreviewHub.updateZoomBounds(minZ, maxZ, activeZoomRatio)
                activeZoomRatio = activeZoomRatio.coerceIn(minZ, maxZ)

                val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val sizes = map?.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()

                val desiredW = targetProfile.width.coerceAtMost(1920)
                val desiredH = targetProfile.height.coerceAtMost(1080)
                val chosen = sizes.firstOrNull { it.width == desiredW && it.height == desiredH }
                    ?: sizes
                        .filter { it.width <= 1920 && it.height <= 1080 }
                        .minByOrNull { abs(it.width - desiredW) + abs(it.height - desiredH) }
                    ?: Size(1280, 720)

                surfaceTexture.setDefaultBufferSize(chosen.width, chosen.height)
                CameraPreviewHub.updateBufferMetrics(chosen.width, chosen.height, orientation)
                val surface = Surface(surfaceTexture)
                previewSurface = surface

                cameraOpenDispatched = true
                manager.openCamera(
                    cameraId,
                    object : CameraDevice.StateCallback() {
                        override fun onOpened(camera: CameraDevice) {
                            if (closed) {
                                camera.close()
                                return
                            }
                            cameraDevice = camera
                            createPreviewSession(camera, surface, h)
                        }

                        override fun onClosed(camera: CameraDevice) {
                            cameraClosedLatch.countDown()
                        }

                        override fun onDisconnected(camera: CameraDevice) {
                            camera.close()
                            cameraDevice = null
                        }

                        override fun onError(camera: CameraDevice, error: Int) {
                            camera.close()
                            cameraDevice = null
                            cameraClosedLatch.countDown()
                        }
                    },
                    h
                )
            } catch (_: Exception) {
                cleanupOnThread()
                cameraClosedLatch.countDown()
            }
        }
    }

    private fun createPreviewSession(camera: CameraDevice, surface: Surface, h: Handler) {
        try {
            val config = SessionConfiguration(
                SessionConfiguration.SESSION_REGULAR,
                listOf(OutputConfiguration(surface)),
                Executor { cmd -> h.post(cmd) },
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (closed) {
                            session.close()
                            return
                        }
                        captureSession = session
                        applyRepeatingPreviewRequest(camera, session, surface, h)
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) = Unit
                }
            )
            camera.createCaptureSession(config)
        } catch (_: Exception) {
        }
    }

    private fun applyRepeatingPreviewRequest(
        camera: CameraDevice,
        session: CameraCaptureSession,
        surface: Surface,
        h: Handler
    ) {
        try {
            val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(surface)
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                CameraZoomApplier.applyZoom(this, cameraChars, activeZoomRatio)
            }
            session.setRepeatingRequest(req.build(), null, h)
        } catch (_: Exception) {
        }
    }

    fun stopSync() {
        if (closed) return
        closed = true
        val h = handler
        if (h != null) {
            val teardownSubmittedLatch = CountDownLatch(1)
            h.post {
                try {
                    cleanupOnThread()
                } finally {
                    teardownSubmittedLatch.countDown()
                }
            }
            try {
                teardownSubmittedLatch.await(1_000L, TimeUnit.MILLISECONDS)
                if (cameraOpenDispatched) {
                    cameraClosedLatch.await(1_500L, TimeUnit.MILLISECONDS)
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        } else {
            cleanupOnThread()
        }
        thread?.quitSafely()
        thread = null
        handler = null
    }

    private fun cleanupOnThread() {
        try {
            captureSession?.stopRepeating()
        } catch (_: Exception) {
        }
        try {
            captureSession?.close()
        } catch (_: Exception) {
        }
        captureSession = null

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
            previewSurface?.release()
        } catch (_: Exception) {
        }
        previewSurface = null
    }
}
