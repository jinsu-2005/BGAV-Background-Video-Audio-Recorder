/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.recording

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.evidencerecorder.app.EvidenceRecorderApp
import com.evidencerecorder.app.R
import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.config.CameraLensPreference
import com.evidencerecorder.app.config.RecorderSettings
import com.evidencerecorder.app.config.SettingsRepository
import com.evidencerecorder.app.config.VideoQualityProfile
import com.evidencerecorder.app.data.RecordingsRepository
import com.evidencerecorder.app.ui.MainActivity
import com.evidencerecorder.app.ui.components.formatBytesCompact
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Transparent Foreground Service saving crash-safe 2-second fragmented MP4 recordings directly into:
 * `<BaseFolder>/<YYYY-MM-DD>/Audio/AUD_*.m4a` and `.../Video/VID_*.mp4`.
 */
class EvidenceRecordingService : Service() {

    companion object {
        const val ACTION_START = "com.evidencerecorder.app.action.START"
        const val ACTION_STOP = "com.evidencerecorder.app.action.STOP"
        const val ACTION_SET_MODE = "com.evidencerecorder.app.action.SET_MODE"
        const val ACTION_SWITCH_LENS = "com.evidencerecorder.app.action.SWITCH_LENS"
        const val ACTION_TOGGLE_LENS = "com.evidencerecorder.app.action.TOGGLE_LENS"
        const val ACTION_SET_PREVIEW_VISIBLE = "com.evidencerecorder.app.action.SET_PREVIEW_VISIBLE"
        const val ACTION_SET_ZOOM = "com.evidencerecorder.app.action.SET_ZOOM"

        const val EXTRA_CAPTURE_MODE = "extra_capture_mode"
        const val EXTRA_CAMERA_LENS = "extra_camera_lens"
        const val EXTRA_PREVIEW_VISIBLE = "extra_preview_visible"
        const val EXTRA_ZOOM_RATIO = "extra_zoom_ratio"

        private val _liveState = MutableStateFlow(LiveRecordingState())
        val liveState: StateFlow<LiveRecordingState> = _liveState.asStateFlow()

        @Volatile
        private var activeInstance: EvidenceRecordingService? = null

        fun startRecording(
            context: Context,
            mode: CaptureMode,
            lens: CameraLensPreference
        ) {
            val intent = Intent(context, EvidenceRecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_CAPTURE_MODE, mode.name)
                putExtra(EXTRA_CAMERA_LENS, lens.name)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopRecording(context: Context) {
            val inst = activeInstance
            if (inst != null) {
                inst.requestStopNow()
                return
            }
            runCatching {
                context.startService(
                    Intent(context, EvidenceRecordingService::class.java).apply { action = ACTION_STOP }
                )
            }
        }

        fun switchCaptureMode(context: Context, mode: CaptureMode) {
            context.startService(
                Intent(context, EvidenceRecordingService::class.java).apply {
                    action = ACTION_SET_MODE
                    putExtra(EXTRA_CAPTURE_MODE, mode.name)
                }
            )
        }

        fun switchCameraLens(context: Context, lens: CameraLensPreference) {
            context.startService(
                Intent(context, EvidenceRecordingService::class.java).apply {
                    action = ACTION_SWITCH_LENS
                    putExtra(EXTRA_CAMERA_LENS, lens.name)
                }
            )
        }

        fun toggleCameraLens(context: Context) {
            context.startService(
                Intent(context, EvidenceRecordingService::class.java).apply {
                    action = ACTION_TOGGLE_LENS
                }
            )
        }

        fun setLivePreviewVisible(context: Context, visible: Boolean) {
            if (!_liveState.value.isRecording) return
            context.startService(
                Intent(context, EvidenceRecordingService::class.java).apply {
                    action = ACTION_SET_PREVIEW_VISIBLE
                    putExtra(EXTRA_PREVIEW_VISIBLE, visible)
                }
            )
        }

        fun setLiveZoomRatio(context: Context, zoomRatio: Float) {
            if (!_liveState.value.isRecording) return
            context.startService(
                Intent(context, EvidenceRecordingService::class.java).apply {
                    action = ACTION_SET_ZOOM
                    putExtra(EXTRA_ZOOM_RATIO, zoomRatio)
                }
            )
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val segmentLock = Any()

    private lateinit var recordingsRepository: RecordingsRepository
    private lateinit var settingsRepository: SettingsRepository
    private var wakeLock: PowerManager.WakeLock? = null
    private var thermalMonitor: ThermalAndStorageMonitor? = null
    private var orientationTracker: DeviceOrientationTracker? = null

    private var currentSettings: RecorderSettings = RecorderSettings()
    private var activeMode: CaptureMode = CaptureMode.AUDIO
    private var activeLens: CameraLensPreference = CameraLensPreference.BACK
    private var activeVideoProfile: VideoQualityProfile = VideoQualityProfile.FULL_1080P_30FPS

    private var audioPipeline: AudioCapturePipeline? = null
    private var videoPipeline: VideoCapturePipeline? = null
    private var activeWriter: DirectSegmentWriter? = null

    @Volatile
    private var pendingRotation: Boolean = false

    @Volatile
    private var awaitingFirstVideoKeyFrame: Boolean = false

    @Volatile
    private var cachedAudioFormat: MediaFormat? = null

    @Volatile
    private var cachedVideoFormat: MediaFormat? = null

    @Volatile
    private var cachedVideoRotation: Int = 90

    @Volatile
    private var activeVideoCodecLabel: String = "HEVC"

    @Volatile
    private var currentPartNumber: Int = 1

    private var tickerJob: Job? = null
    private var lowStorageNotified: Boolean = false
    private val stopRequested = AtomicBoolean(false)

    internal fun requestStopNow() {
        if (stopRequested.compareAndSet(false, true)) {
            serviceScope.launch { stopSessionInternal() }
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        val app = application as EvidenceRecorderApp
        recordingsRepository = app.container.recordingsRepository
        settingsRepository = app.container.settingsRepository
        thermalMonitor = ThermalAndStorageMonitor(this) { status, label ->
            handleThermalChange(status, label)
        }
        orientationTracker = DeviceOrientationTracker(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val requestedMode = intent.getStringExtra(EXTRA_CAPTURE_MODE)
                    ?.let { n -> CaptureMode.entries.firstOrNull { it.name == n } }
                    ?: CaptureMode.AUDIO
                val requestedLens = intent.getStringExtra(EXTRA_CAMERA_LENS)
                    ?.let { n -> CameraLensPreference.entries.firstOrNull { it.name == n } }
                    ?: CameraLensPreference.BACK
                beginSession(requestedMode, requestedLens)
            }
            ACTION_SET_MODE -> {
                val requestedMode = intent.getStringExtra(EXTRA_CAPTURE_MODE)
                    ?.let { n -> CaptureMode.entries.firstOrNull { it.name == n } }
                if (requestedMode != null && _liveState.value.isRecording) {
                    transitionCaptureMode(requestedMode, thermalReason = null)
                }
            }
            ACTION_SWITCH_LENS -> {
                val requestedLens = intent.getStringExtra(EXTRA_CAMERA_LENS)
                    ?.let { n -> CameraLensPreference.entries.firstOrNull { it.name == n } }
                if (requestedLens != null && _liveState.value.isRecording && requestedLens != activeLens) {
                    applyLensSwitch(requestedLens)
                }
            }
            ACTION_TOGGLE_LENS -> {
                if (_liveState.value.isRecording) {
                    val nextLens = if (activeLens == CameraLensPreference.BACK) {
                        CameraLensPreference.FRONT
                    } else {
                        CameraLensPreference.BACK
                    }
                    applyLensSwitch(nextLens)
                }
            }
            ACTION_SET_PREVIEW_VISIBLE -> {
                val visible = intent.getBooleanExtra(EXTRA_PREVIEW_VISIBLE, true)
                currentSettings = currentSettings.copy(showVideoPreview = visible)
                videoPipeline?.setPreviewEnabled(visible)
            }
            ACTION_SET_ZOOM -> {
                val zoom = intent.getFloatExtra(EXTRA_ZOOM_RATIO, 1f)
                videoPipeline?.setZoomRatio(zoom)
            }
            ACTION_STOP -> {
                requestStopNow()
            }
        }
        return START_NOT_STICKY
    }

    private fun applyLensSwitch(nextLens: CameraLensPreference) {
        activeLens = nextLens
        _liveState.update { it.copy(cameraLens = nextLens) }
        serviceScope.launch { settingsRepository.setCameraLens(nextLens) }
        if (activeMode.usesCamera) {
            restartVideoPipeline()
        } else {
            updateNotification()
        }
    }

    private fun beginSession(requestedMode: CaptureMode, requestedLens: CameraLensPreference) {
        if (_liveState.value.isRecording) {
            if (requestedMode != activeMode) {
                transitionCaptureMode(requestedMode, thermalReason = null)
            }
            return
        }

        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
            CameraPreviewHub.clearRecordingTransitionFlag()
            _liveState.update {
                it.copy(
                    captureMode = requestedMode,
                    lastErrorBanner = "Microphone permission required"
                )
            }
            stopSelf()
            return
        }

        currentSettings = runBlocking(Dispatchers.IO) { settingsRepository.getSnapshot() }
        activeLens = requestedLens
        activeVideoProfile = currentSettings.videoProfile

        val effectiveStartMode = if (requestedMode.usesCamera && hasPermission(Manifest.permission.CAMERA)) {
            CaptureMode.VIDEO
        } else {
            CaptureMode.AUDIO
        }
        activeMode = effectiveStartMode

        val promoted = promoteForeground(includeCamera = effectiveStartMode.usesCamera)
        if (!promoted) {
            activeMode = CaptureMode.AUDIO
            CameraPreviewHub.clearRecordingTransitionFlag()
            if (!promoteForeground(includeCamera = false)) {
                _liveState.update { it.copy(lastErrorBanner = "Could not start recording service") }
                stopSelf()
                return
            }
        }

        acquireWakeLock()
        stopRequested.set(false)
        lowStorageNotified = false
        currentPartNumber = 1
        if (activeMode.usesCamera) {
            orientationTracker?.start()
        }

        serviceScope.launch {
            try {
                settingsRepository.setLastCaptureMode(activeMode)
                val baseDir = recordingsRepository.storageResolver.activeBaseFolder(currentSettings)
                val storageStatus = thermalMonitor!!.evaluateFreeStorage(baseDir, currentSettings.lowStorageAlertGb)
                if (storageStatus.mustStopSafely) {
                    postAlertNotification("Storage Full", storageStatus.warningMessage ?: "Not enough free storage")
                    _liveState.update {
                        it.copy(
                            isRecording = false,
                            captureMode = activeMode,
                            lowStorageWarning = storageStatus.warningMessage
                        )
                    }
                    stopSessionInternal()
                    return@launch
                } else if (storageStatus.isLowSpaceWarning) {
                    lowStorageNotified = true
                    postAlertNotification("Low Storage Alert", storageStatus.warningMessage ?: "Device storage is low.")
                }

                val startElapsed = SystemClock.elapsedRealtime()
                _liveState.value = LiveRecordingState(
                    isRecording = true,
                    captureMode = activeMode,
                    cameraLens = activeLens,
                    audioProfile = currentSettings.audioProfile,
                    videoProfile = activeVideoProfile,
                    sessionStartedElapsedMs = startElapsed,
                    segmentStartedElapsedMs = startElapsed,
                    currentPartNumber = 1,
                    lowStorageWarning = if (storageStatus.isLowSpaceWarning) storageStatus.warningMessage else null
                )

                thermalMonitor?.startThermalMonitoring()
                startAudioPipeline()

                if (activeMode.usesCamera) {
                    awaitingFirstVideoKeyFrame = true
                    startVideoPipeline()
                } else {
                    CameraPreviewHub.clearRecordingTransitionFlag()
                }

                startMonitoringTicker()
                updateNotification()
            } catch (e: Exception) {
                CameraPreviewHub.clearRecordingTransitionFlag()
                _liveState.update {
                    it.copy(
                        isRecording = false,
                        captureMode = activeMode,
                        lastErrorBanner = "Start failed: ${e.message}"
                    )
                }
                stopSessionInternal()
            }
        }
    }

    private fun startAudioPipeline() {
        val pipeline = AudioCapturePipeline(
            context = this,
            profile = currentSettings.audioProfile,
            onFormatReady = { format ->
                cachedAudioFormat = format
                synchronized(segmentLock) {
                    if (activeWriter == null && !awaitingFirstVideoKeyFrame) {
                        openNewFileLocked(expectsVideo = false)
                    } else {
                        activeWriter?.configureAudioTrack(format)
                    }
                }
            },
            onEncodedSample = { data, info ->
                handleAudioSample(data, info)
            },
            onAudioLevel = { rms ->
                _liveState.update { it.copy(audioLevelNormalized = rms) }
            },
            onCallInterruptionChanged = { interrupted, reason ->
                _liveState.update {
                    it.copy(
                        audioInterruptedByCall = interrupted,
                        lastErrorBanner = if (interrupted) reason else null
                    )
                }
                updateNotification()
            },
            onError = { err ->
                _liveState.update { it.copy(lastErrorBanner = err) }
            }
        )
        audioPipeline = pipeline
        pipeline.start()
    }

    private fun startVideoPipeline() {
        stopVideoPipelineOnly()
        orientationTracker?.start()
        val pipeline = VideoCapturePipeline(
            context = this,
            videoProfile = activeVideoProfile,
            codecPreference = currentSettings.videoCodec,
            lensPreference = activeLens,
            allowPreview = currentSettings.showVideoPreview,
            initialDeviceClockwiseDegrees = DeviceOrientationTracker.latestClockwiseDegrees,
            onFormatReady = { format, codecLabel, rotation ->
                cachedVideoFormat = format
                activeVideoCodecLabel = codecLabel
                cachedVideoRotation = rotation
                _liveState.update { it.copy(activeVideoCodecLabel = codecLabel) }
            },
            onEncodedSample = { data, info ->
                handleVideoSample(data, info)
            },
            onError = { err ->
                _liveState.update { it.copy(lastErrorBanner = err) }
                if (_liveState.value.isRecording && activeMode.usesCamera) {
                    transitionCaptureMode(CaptureMode.AUDIO, thermalReason = err)
                }
            }
        )
        videoPipeline = pipeline
        pipeline.start()
    }

    private fun stopVideoPipelineOnly() {
        val old = videoPipeline
        videoPipeline = null
        cachedVideoFormat = null
        old?.stop()
    }

    private fun handleAudioSample(data: ByteBuffer, info: MediaCodec.BufferInfo) {
        var writerToClose: DirectSegmentWriter? = null
        synchronized(segmentLock) {
            val current = activeWriter
            if (current == null) {
                if (cachedAudioFormat != null && !awaitingFirstVideoKeyFrame) {
                    openNewFileLocked(expectsVideo = false)
                }
            } else if (!current.expectsVideoTrack && pendingRotation) {
                pendingRotation = false
                writerToClose = current
                openNewFileLocked(expectsVideo = false)
            }
            activeWriter?.writeAudioSample(data, info)
        }
        writerToClose?.let { finalizeWriterAsync(it) }
    }

    private fun handleVideoSample(data: ByteBuffer, info: MediaCodec.BufferInfo) {
        val isKeyFrame = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
        var writerToClose: DirectSegmentWriter? = null

        synchronized(segmentLock) {
            if (awaitingFirstVideoKeyFrame) {
                if (!isKeyFrame || cachedAudioFormat == null || cachedVideoFormat == null) return
                awaitingFirstVideoKeyFrame = false
                pendingRotation = false
                writerToClose = activeWriter
                openNewFileLocked(expectsVideo = true)
            } else if (pendingRotation && isKeyFrame) {
                pendingRotation = false
                writerToClose = activeWriter
                openNewFileLocked(expectsVideo = true)
            }
            activeWriter?.writeVideoSample(data, info)
        }

        writerToClose?.let { finalizeWriterAsync(it) }
    }

    private fun openNewFileLocked(expectsVideo: Boolean) {
        val audioFmt = cachedAudioFormat ?: return
        val videoFmt = if (expectsVideo) cachedVideoFormat else null
        if (expectsVideo && videoFmt == null) return

        val tag = if (expectsVideo) activeVideoProfile.fileTag else ""
        val target = recordingsRepository.storageResolver.createOutputTarget(
            settings = currentSettings,
            isVideo = expectsVideo,
            qualityTag = tag
        )
        val writer = DirectSegmentWriter(target, expectsVideoTrack = expectsVideo)
        writer.configureAudioTrack(audioFmt)
        if (expectsVideo && videoFmt != null) {
            writer.configureVideoTrack(videoFmt, cachedVideoRotation)
        }

        activeWriter = writer
        val partNum = currentPartNumber++
        _liveState.update {
            it.copy(
                currentFileName = target.displayName,
                currentPartNumber = partNum,
                segmentStartedElapsedMs = SystemClock.elapsedRealtime()
            )
        }
    }

    private fun finalizeWriterAsync(writer: DirectSegmentWriter) {
        serviceScope.launch {
            val metrics = writer.closeAndCollectMetrics()
            if (metrics.sampleCount > 0L && metrics.bytesWritten > 0L) {
                val mime = if (metrics.isVideo) "video/mp4" else "audio/mp4"
                metrics.outputFile?.let { recordingsRepository.notifyMediaScanner(it, mime) }
                recordingsRepository.refresh()
            } else {
                metrics.target.deleteOutput()
            }
        }
    }

    private fun transitionCaptureMode(targetMode: CaptureMode, thermalReason: String?) {
        if (targetMode == activeMode) return

        if (targetMode.usesCamera) {
            if (!hasPermission(Manifest.permission.CAMERA)) {
                _liveState.update { it.copy(lastErrorBanner = "Camera permission needed") }
                return
            }
            if (!promoteForeground(includeCamera = true)) {
                _liveState.update { it.copy(lastErrorBanner = "Open app to switch to camera") }
                return
            }
        }

        activeMode = targetMode
        _liveState.update {
            it.copy(
                captureMode = targetMode,
                videoProfile = activeVideoProfile,
                lastErrorBanner = thermalReason
            )
        }

        serviceScope.launch {
            if (thermalReason == null) {
                settingsRepository.setLastCaptureMode(targetMode)
            }
            if (targetMode.usesCamera) {
                awaitingFirstVideoKeyFrame = true
                startVideoPipeline()
            } else {
                awaitingFirstVideoKeyFrame = false
                orientationTracker?.stop()
                stopVideoPipelineOnly()
                var writerToClose: DirectSegmentWriter? = null
                synchronized(segmentLock) {
                    val cur = activeWriter
                    if (cur != null && cur.expectsVideoTrack) {
                        writerToClose = cur
                        openNewFileLocked(expectsVideo = false)
                    }
                }
                writerToClose?.let { finalizeWriterAsync(it) }
                promoteForeground(includeCamera = false)
            }
            updateNotification()
        }
    }

    private fun restartVideoPipeline() {
        serviceScope.launch {
            awaitingFirstVideoKeyFrame = true
            startVideoPipeline()
            updateNotification()
        }
    }

    private fun handleThermalChange(status: Int, label: String) {
        _liveState.update { it.copy(thermalStatusLabel = label) }
        if (!_liveState.value.isRecording || !activeMode.usesCamera) return

        if (status >= PowerManager.THERMAL_STATUS_CRITICAL) {
            postAlertNotification("Thermal Protection", "Device is hot — switched to Audio to keep recording.")
            transitionCaptureMode(CaptureMode.AUDIO, thermalReason = "Hot device — switched to Audio")
        } else if (status == PowerManager.THERMAL_STATUS_SEVERE && activeVideoProfile.targetFps > 8) {
            activeVideoProfile = VideoQualityProfile.POCKET_720P_8FPS
            _liveState.update {
                it.copy(
                    videoProfile = activeVideoProfile,
                    lastErrorBanner = "Warm device — stepped down to 720p 8fps"
                )
            }
            restartVideoPipeline()
        }
    }

    private fun startMonitoringTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            var tickCount = 0
            while (isActive && _liveState.value.isRecording) {
                delay(1_000L)
                tickCount++
                val state = _liveState.value
                val nowElapsed = SystemClock.elapsedRealtime()
                val segElapsed = nowElapsed - state.segmentStartedElapsedMs

                val currentBytes = synchronized(segmentLock) {
                    activeWriter?.currentBytesWritten() ?: 0L
                }
                _liveState.update { it.copy(currentFileBytes = currentBytes) }

                val splitMinutes = currentSettings.autoSplitInterval.minutes
                if (splitMinutes > 0 &&
                    segElapsed >= splitMinutes * 60_000L &&
                    !pendingRotation &&
                    !awaitingFirstVideoKeyFrame
                ) {
                    pendingRotation = true
                    if (activeMode.usesCamera) {
                        videoPipeline?.requestImmediateKeyFrame()
                    }
                }

                // Update file size in notification every 4s while native chronometer ticks every second at zero CPU!
                if (tickCount % 4 == 0) {
                    updateNotification()
                }

                if (tickCount % 10 == 0) {
                    currentSettings = settingsRepository.getSnapshot()
                    val baseDir = recordingsRepository.storageResolver.activeBaseFolder(currentSettings)
                    val status = thermalMonitor!!.evaluateFreeStorage(baseDir, currentSettings.lowStorageAlertGb)
                    _liveState.update { it.copy(lowStorageWarning = status.warningMessage) }
                    if (status.mustStopSafely) {
                        postAlertNotification("Storage Full", status.warningMessage ?: "Recording saved safely.")
                        stopSessionInternal()
                        return@launch
                    } else if (status.isLowSpaceWarning && !lowStorageNotified) {
                        lowStorageNotified = true
                        postAlertNotification("Low Storage Alert", status.warningMessage ?: "Device storage is low.")
                    } else if (!status.isLowSpaceWarning) {
                        lowStorageNotified = false
                    }
                }
            }
        }
    }

    private suspend fun stopSessionInternal() {
        tickerJob?.cancel()
        tickerJob = null
        thermalMonitor?.stopThermalMonitoring()
        orientationTracker?.stop()
        awaitingFirstVideoKeyFrame = false
        pendingRotation = false

        stopVideoPipelineOnly()
        CameraPreviewHub.clearRecordingTransitionFlag()
        audioPipeline?.stop()
        audioPipeline = null

        val finalWriter = synchronized(segmentLock) {
            val w = activeWriter
            activeWriter = null
            w
        }
        if (finalWriter != null) {
            val metrics = finalWriter.closeAndCollectMetrics()
            if (metrics.sampleCount > 0L && metrics.bytesWritten > 0L) {
                val mime = if (metrics.isVideo) "video/mp4" else "audio/mp4"
                metrics.outputFile?.let { recordingsRepository.notifyMediaScanner(it, mime) }
            } else {
                metrics.target.deleteOutput()
            }
        }

        recordingsRepository.refresh()
        // CRITICAL: preserve captureMode & cameraLens so Video -> Stop -> Record ALWAYS stays on Video!
        _liveState.value = LiveRecordingState(
            isRecording = false,
            captureMode = activeMode,
            cameraLens = activeLens,
            audioProfile = currentSettings.audioProfile,
            videoProfile = activeVideoProfile
        )

        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun promoteForeground(includeCamera: Boolean): Boolean {
        val serviceType = if (includeCamera) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        return try {
            ServiceCompat.startForeground(
                this,
                AppBranding.FOREGROUND_NOTIFICATION_ID,
                buildNotification(),
                serviceType
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(AppBranding.FOREGROUND_NOTIFICATION_ID, buildNotification())
    }

    private fun postAlertNotification(title: String, text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = PendingIntent.getActivity(
            this,
            15,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, AppBranding.NOTIFICATION_CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_bgav)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        nm.notify(AppBranding.ALERT_NOTIFICATION_ID, notif)
    }

    private fun buildNotification(): Notification {
        val state = _liveState.value
        val elapsedMs = if (state.sessionStartedElapsedMs > 0L) {
            (SystemClock.elapsedRealtime() - state.sessionStartedElapsedMs).coerceAtLeast(0L)
        } else 0L
        val chronometerBaseWallMs = System.currentTimeMillis() - elapsedMs

        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, EvidenceRecordingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (activeMode.usesCamera) {
            "BGAV • Video (${activeVideoProfile.shortChip} • ${activeLens.label})"
        } else {
            "BGAV • Audio (${currentSettings.audioProfile.shortChip})"
        }

        val filePart = state.currentFileName.ifBlank { "Initializing stream…" }
        val sizePart = if (state.currentFileBytes > 0L) " • ${formatBytesCompact(state.currentFileBytes)}" else ""
        val pausePart = if (state.audioInterruptedByCall) " • Mic paused (call)" else ""
        val subtitle = "$filePart$sizePart$pausePart"

        val builder = NotificationCompat.Builder(this, AppBranding.NOTIFICATION_CHANNEL_RECORDING)
            .setSmallIcon(R.drawable.ic_stat_bgav)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setSubText(AppBranding.APP_SHORT_NAME)
            .setWhen(chronometerBaseWallMs)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setColor(0xFF334155.toInt())
            .setColorized(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent)

        builder.addAction(0, "Stop", stopIntent)

        if (activeMode.usesCamera) {
            val flipLensIntent = PendingIntent.getService(
                this,
                14,
                Intent(this, EvidenceRecordingService::class.java).apply {
                    action = ACTION_TOGGLE_LENS
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val audioOnlyIntent = PendingIntent.getService(
                this,
                12,
                Intent(this, EvidenceRecordingService::class.java).apply {
                    action = ACTION_SET_MODE
                    putExtra(EXTRA_CAPTURE_MODE, CaptureMode.AUDIO.name)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Flip Camera", flipLensIntent)
            builder.addAction(0, "Audio Only", audioOnlyIntent)
        } else {
            val videoViaActivity = PendingIntent.getActivity(
                this,
                13,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(MainActivity.EXTRA_START_VIDEO_FROM_EXTERNAL, true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Switch to Video", videoViaActivity)
            builder.addAction(0, "Open BGAV", openAppIntent)
        }

        return builder.build()
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BGAV::ActiveSession").apply {
            setReferenceCounted(false)
            acquire(12 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        if (_liveState.value.isRecording && stopRequested.compareAndSet(false, true)) {
            runBlocking(Dispatchers.IO) { stopSessionInternal() }
        }
        orientationTracker?.stop()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }
}
