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

        const val EXTRA_CAPTURE_MODE = "extra_capture_mode"
        const val EXTRA_CAMERA_LENS = "extra_camera_lens"
        const val EXTRA_PREVIEW_VISIBLE = "extra_preview_visible"

        private val _liveState = MutableStateFlow(LiveRecordingState())
        val liveState: StateFlow<LiveRecordingState> = _liveState.asStateFlow()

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
            context.startService(
                Intent(context, EvidenceRecordingService::class.java).apply { action = ACTION_STOP }
            )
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
