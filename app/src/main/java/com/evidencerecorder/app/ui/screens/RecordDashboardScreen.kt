package com.evidencerecorder.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.view.TextureView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.config.AudioProfile
import com.evidencerecorder.app.config.CameraLensPreference
import com.evidencerecorder.app.config.VideoCodecPreference
import com.evidencerecorder.app.config.VideoQualityProfile
import com.evidencerecorder.app.recording.CameraPreviewHub
import com.evidencerecorder.app.recording.CaptureMode
import com.evidencerecorder.app.recording.DeviceOrientationTracker
import com.evidencerecorder.app.recording.PreviewBufferMetrics
import com.evidencerecorder.app.ui.MainViewModel
import com.evidencerecorder.app.ui.components.CameraLensFlipButton
import com.evidencerecorder.app.ui.components.formatBytesCompact
import com.evidencerecorder.app.ui.components.formatDurationClock
import com.evidencerecorder.app.ui.components.tactileClick
import com.evidencerecorder.app.ui.theme.AppTheme
import kotlinx.coroutines.delay

private enum class StageVisualState {
    AUDIO_WAVEFORM,
    VIDEO_LIVE_PREVIEW,
    VIDEO_STEALTH_CARD
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordDashboardScreen(
    viewModel: MainViewModel,
    isPageActive: Boolean,
    onRequestStart: (CaptureMode) -> Unit,
    onRequestModeSwitch: (CaptureMode) -> Unit,
    onOpenFiles: () -> Unit
) {
    val context = LocalContext.current
    val liveState by viewModel.liveRecordingState.collectAsStateWithLifecycle()
    val selectedModeBeforeStart by viewModel.selectedModeBeforeStart.collectAsStateWithLifecycle()
    val selectedLens by viewModel.selectedLens.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val previewMetrics by CameraPreviewHub.bufferMetrics.collectAsStateWithLifecycle()

    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors

    val displayedMode = if (liveState.isRecording) liveState.captureMode else selectedModeBeforeStart
    val displayedLens = if (liveState.isRecording) liveState.cameraLens else selectedLens
    val activeVideoPreset = if (liveState.isRecording) liveState.videoProfile else settings.videoProfile
    val activeAudioPreset = if (liveState.isRecording) liveState.audioProfile else settings.audioProfile

    var isResumed by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { isResumed = true }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        isResumed = false
        CameraPreviewHub.stopStandbyPreviewSync()
    }

    // Keep physical device tilt sampled while framing Video so the very first keyframe has exact rotation
    DisposableEffect(displayedMode.usesCamera, isPageActive, isResumed) {
        val tracker = if (displayedMode.usesCamera && isPageActive && isResumed) {
            DeviceOrientationTracker(context).also { it.start() }
        } else null
        onDispose {
            tracker?.stop()
        }
    }

    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    // Allocation-free fixed FloatArray ring buffer for 120Hz smooth waveform & VU meter
    val ringSamples = remember { FloatArray(36) }
    var ringCursor by remember { mutableIntStateOf(0) }
    var waveformTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(liveState.isRecording, isPageActive, isResumed) {
        if (!liveState.isRecording) {
            ringSamples.fill(0f)
            ringCursor = 0
            waveformTick++
            return@LaunchedEffect
        }
        while (liveState.isRecording && isPageActive && isResumed) {
            nowElapsed = SystemClock.elapsedRealtime()
            ringSamples[ringCursor] = liveState.audioLevelNormalized.coerceIn(0.06f, 1f)
            ringCursor = (ringCursor + 1) % ringSamples.size
            waveformTick++
            delay(80L)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "recordPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    var showQualitySheet by remember { mutableStateOf(false) }

    val sessionSec = if (liveState.isRecording && liveState.sessionStartedElapsedMs > 0L) {
        ((nowElapsed - liveState.sessionStartedElapsedMs) / 1000L).coerceAtLeast(0L)
    } else 0L

    val hasCameraPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    val stageState = when {
