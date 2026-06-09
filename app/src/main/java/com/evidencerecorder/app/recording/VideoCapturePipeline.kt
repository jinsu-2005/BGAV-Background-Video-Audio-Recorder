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
