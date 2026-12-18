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
import kotlin.math.abs

data class PreviewBufferMetrics(
    val bufferWidth: Int = 1280,
    val bufferHeight: Int = 720,
    val sensorOrientation: Int = 90
)

/**
 * Single-owner Camera2 preview & HAL handoff coordinator:
 *  1) Standby live viewfinder preview (before tapping Record)
 *  2) Active VideoCapturePipeline recording preview (with seamless detach when Hide Preview
 *     is tapped or the app moves to background so hardware MediaCodec never drops frames).
 *
 * Uses `isRecordingTransitionInFlight` + `CameraDevice.StateCallback.onClosed` latches so
 * StandbyPreview and VideoCapturePipeline never collide on the physical Camera2 HAL.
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
    private var standbyController: StandbyCameraPreviewController? = null

    @Volatile
    var isRecordingTransitionInFlight: Boolean = false
        private set

    private val _bufferMetrics = MutableStateFlow(PreviewBufferMetrics())
    val bufferMetrics: StateFlow<PreviewBufferMetrics> = _bufferMetrics.asStateFlow()

    fun updateBufferMetrics(width: Int, height: Int, sensorOrientation: Int) {
        _bufferMetrics.value = PreviewBufferMetrics(width, height, sensorOrientation)
    }

    /**
     * Marks a Video recording start transition in flight and synchronously awaits full HAL
     * `onClosed` release of any active standby preview camera before the foreground service opens Camera2.
     */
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
                targetProfile = targetProfile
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

/**
 * Lightweight preview-only Camera2 controller used while framing a shot in Video mode BEFORE tapping Record.
 * Releases synchronously and awaits `CameraDevice.StateCallback.onClosed` before VideoCapturePipeline opens.
 */
private class StandbyCameraPreviewController(
    private val context: Context,
    private val lens: CameraLensPreference,
    private val surfaceTexture: SurfaceTexture,
    private val targetProfile: VideoQualityProfile
) {
    @Volatile
    private var closed = false

    @Volatile
    private var cameraOpenDispatched = false

    private val cameraClosedLatch = CountDownLatch(1)

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewSurface: Surface? = null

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
                val orientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
                val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val sizes = map?.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()

                val desiredW = targetProfile.width.coerceAtMost(1920)
                val desiredH = targetProfile.height.coerceAtMost(1080)
                val chosen = sizes
                    .filter { it.width <= 1920 && it.height <= 1088 }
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
                        try {
                            val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                addTarget(surface)
                                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                            }
                            session.setRepeatingRequest(req.build(), null, h)
                        } catch (_: Exception) {
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) = Unit
                }
            )
            camera.createCaptureSession(config)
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
