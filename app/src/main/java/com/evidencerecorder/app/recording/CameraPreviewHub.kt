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
