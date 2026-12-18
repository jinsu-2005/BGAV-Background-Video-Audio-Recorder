/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.view.TextureView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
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
import com.evidencerecorder.app.recording.CameraZoomState
import com.evidencerecorder.app.recording.CaptureMode
import com.evidencerecorder.app.recording.DeviceOrientationTracker
import com.evidencerecorder.app.recording.PreviewBufferMetrics
import com.evidencerecorder.app.ui.MainViewModel
import com.evidencerecorder.app.ui.components.CameraLensFlipButton
import com.evidencerecorder.app.ui.components.formatBytesCompact
import com.evidencerecorder.app.ui.components.formatDurationClock
import com.evidencerecorder.app.ui.components.tactileClick
import com.evidencerecorder.app.ui.theme.AppTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    val storageSnapshot by viewModel.storageSnapshot.collectAsStateWithLifecycle()
    val previewMetrics by CameraPreviewHub.bufferMetrics.collectAsStateWithLifecycle()
    val zoomState by viewModel.zoomState.collectAsStateWithLifecycle()

    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors
    val isDark = AppTheme.isDark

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

    // Dedicated resilient timer loop independent of isResumed so live clock NEVER freezes at 00:00
    LaunchedEffect(liveState.isRecording, liveState.sessionStartedElapsedMs) {
        if (!liveState.isRecording) return@LaunchedEffect
        while (true) {
            nowElapsed = SystemClock.elapsedRealtime()
            delay(250L)
        }
    }

    LaunchedEffect(liveState.isRecording, isPageActive, isResumed) {
        if (!liveState.isRecording) {
            ringSamples.fill(0f)
            ringCursor = 0
            waveformTick++
            return@LaunchedEffect
        }
        while (liveState.isRecording && isPageActive && isResumed) {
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
        !displayedMode.usesCamera -> StageVisualState.AUDIO_WAVEFORM
        settings.showVideoPreview && hasCameraPermission && isPageActive && isResumed -> StageVisualState.VIDEO_LIVE_PREVIEW
        else -> StageVisualState.VIDEO_STEALTH_CARD
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        // Top Header Bar: Brand Title + Preview Toggle Pill (in Video mode) or Active Codec Chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = AppBranding.APP_SHORT_NAME,
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onBackground
                )
                Surface(
                    color = if (liveState.isRecording) semantics.recordRedContainer else colors.surfaceContainerHigh,
                    shape = RoundedCornerShape(10.dp),
                    modifier = if (!liveState.isRecording) {
                        Modifier.border(1.dp, colors.outlineVariant.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                    } else Modifier
                ) {
                    Text(
                        text = if (displayedMode.usesCamera) settings.videoCodec.shortBadge else "AAC",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (liveState.isRecording) semantics.recordRed else colors.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (displayedMode.usesCamera) {
                Surface(
                    color = if (settings.showVideoPreview) colors.primaryContainer else colors.surfaceContainerHigh,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .border(
                            1.dp,
                            if (settings.showVideoPreview && isDark) colors.primary.copy(alpha = 0.45f)
                            else colors.outlineVariant.copy(alpha = 0.85f),
                            RoundedCornerShape(20.dp)
                        )
                        .semantics {
                            contentDescription = if (settings.showVideoPreview) "Hide preview" else "Show preview"
                            role = Role.Button
                        }
                        .tactileClick { viewModel.setLivePreviewVisibility(!settings.showVideoPreview) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (settings.showVideoPreview) {
                                Icons.Rounded.Visibility
                            } else {
                                Icons.Rounded.VisibilityOff
                            },
                            contentDescription = null,
                            tint = if (settings.showVideoPreview) colors.onPrimaryContainer else colors.onSurface,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (settings.showVideoPreview) "Preview On" else "Preview Off",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (settings.showVideoPreview) colors.onPrimaryContainer else colors.onSurface
                        )
                    }
                }
            } else {
                Surface(
                    color = colors.surfaceContainerHigh,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, colors.outlineVariant.copy(alpha = 0.85f), RoundedCornerShape(20.dp))
                        .tactileClick {
                            if (liveState.isRecording) {
                                viewModel.postUiMessage("Stop recording to switch audio quality")
                            } else {
                                showQualitySheet = true
                            }
                        }
                ) {
                    Text(
                        text = activeAudioPreset.shortChip,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Conditional Alert Banner (live storage/thermal/call OR idle low-storage warning!)
        val idleLowStorageBanner = if (!liveState.isRecording && storageSnapshot.freeBytes > 0L) {
            val thresholdBytes = settings.lowStorageAlertGb.toLong().coerceAtLeast(1L) * 1_000_000_000L
            if (storageSnapshot.freeBytes <= thresholdBytes) {
                if (storageSnapshot.freeBytes <= 1_000_000_000L) {
                    "Low storage: ${storageSnapshot.freeBytes / 1_000_000L} MB free"
                } else {
                    String.format(
                        java.util.Locale.US,
                        "Low storage: %.1f GB free (alert set at %d GB)",
                        storageSnapshot.freeBytes / 1_000_000_000.0,
                        settings.lowStorageAlertGb
                    )
                }
            } else null
        } else null
        val alertText = liveState.lowStorageWarning ?: liveState.lastErrorBanner ?: idleLowStorageBanner
        if (!alertText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = semantics.warningAmberContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = semantics.warningAmber,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = alertText,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantics.onWarningAmberContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Center Stage: Smooth Morph between Audio Stage, Live Video Viewfinder, & Stealth Video Card
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = stageState,
                transitionSpec = {
                    (fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220))) togetherWith
                        fadeOut(tween(160))
                },
                label = "stageMorph"
            ) { targetStage ->
                when (targetStage) {
                    StageVisualState.VIDEO_LIVE_PREVIEW -> {
                        LiveCameraPreviewCard(
                            lens = displayedLens,
                            videoProfile = activeVideoPreset,
                            codecBadge = settings.videoCodec.shortBadge,
                            zoomState = zoomState,
                            isRecording = liveState.isRecording,
                            pulseAlpha = pulseAlpha,
                            sessionSec = sessionSec,
                            currentBytes = liveState.currentFileBytes,
                            ringSamples = ringSamples,
                            ringCursor = ringCursor,
                            waveformTick = waveformTick,
                            previewMetrics = previewMetrics,
                            onZoomChange = { viewModel.setZoomRatio(it) },
                            onHidePreview = { viewModel.setLivePreviewVisibility(false) }
                        )
                    }
                    StageVisualState.VIDEO_STEALTH_CARD -> {
                        StealthVideoStageCard(
                            isRecording = liveState.isRecording,
                            lens = displayedLens,
                            videoProfile = activeVideoPreset,
                            codecBadge = settings.videoCodec.shortBadge,
                            sessionSec = sessionSec,
                            currentBytes = liveState.currentFileBytes,
                            pulseAlpha = pulseAlpha,
                            ringSamples = ringSamples,
                            ringCursor = ringCursor,
                            waveformTick = waveformTick,
                            audioInterrupted = liveState.audioInterruptedByCall,
                            onShowPreview = { viewModel.setLivePreviewVisibility(true) }
                        )
                    }
                    StageVisualState.AUDIO_WAVEFORM -> {
                        AudioWaveformStage(
                            isRecording = liveState.isRecording,
                            audioProfile = activeAudioPreset,
                            sessionSec = sessionSec,
                            currentBytes = liveState.currentFileBytes,
                            pulseAlpha = pulseAlpha,
                            ringSamples = ringSamples,
                            ringCursor = ringCursor,
                            waveformTick = waveformTick,
                            audioInterrupted = liveState.audioInterruptedByCall
                        )
                    }
                }
            }
        }

        // Clean 2-Way Mode Segmented Bar (Audio | Video)
        AudioVideoModeBar(
            selected = displayedMode,
            isRecording = liveState.isRecording,
            onSelect = { mode -> onRequestModeSwitch(mode) }
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Symmetric Ergonomic Control Row:
        // Left = Quality (for BOTH Audio & Video!) | Center = Shutter | Right = Camera Flip (Video) or Files (Audio)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Slot: Quality Selector for BOTH Video & Audio!
            val leftQualityLabel = if (displayedMode.usesCamera) {
                activeVideoPreset.dockLabel
            } else {
                activeAudioPreset.shortChip
            }
            DockActionButton(
                icon = Icons.Rounded.HighQuality,
                label = leftQualityLabel,
                contentDesc = if (displayedMode.usesCamera) "Video quality" else "Audio quality",
                highlighted = !liveState.isRecording,
                onClick = {
                    if (liveState.isRecording) {
                        viewModel.postUiMessage("Stop recording to change quality preset")
                    } else {
                        showQualitySheet = true
                    }
                }
            )

            // Center Tactile Dual-Ring Record / Stop Shutter
            TactileShutterButton(
                isRecording = liveState.isRecording,
                isVideoMode = displayedMode.usesCamera,
                ringColor = if (liveState.isRecording) semantics.recordRed else colors.primary,
                shutterColor = semantics.recordRed,
                pulseAlpha = pulseAlpha,
                onClick = {
                    if (liveState.isRecording) {
                        viewModel.stopRecording()
                    } else {
                        // Always pass displayedMode so Video mode NEVER accidentally starts Audio!
                        onRequestStart(displayedMode)
                    }
                }
            )

            // Right Slot: Distinct 3D Rear/Front Camera Flip (Video) or Files Shortcut (Audio)
            if (displayedMode.usesCamera) {
                CameraLensFlipButton(
                    lens = displayedLens,
                    enabled = true,
                    onFlip = { viewModel.flipCameraLens() }
                )
            } else {
                DockActionButton(
                    icon = Icons.Rounded.FolderOpen,
                    label = "Files",
                    contentDesc = "Open recordings",
                    highlighted = true,
                    onClick = onOpenFiles
                )
            }
        }
    }

    // Full-Height Scrollable Video & Audio Quality Changer Bottom Sheet
    if (showQualitySheet) {
        val qualitySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showQualitySheet = false },
            sheetState = qualitySheetState,
            containerColor = colors.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (displayedMode.usesCamera) "Video Quality & Codec" else "Audio Quality",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface
                    )
                    Surface(
                        color = colors.primaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (displayedMode.usesCamera) settings.videoProfile.shortChip else settings.audioProfile.shortChip,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (displayedMode.usesCamera) {
                    // Inline HEVC (H.265) vs H.264 (AVC) Codec Switcher right inside the sheet
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceContainerHigh)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        VideoCodecPreference.entries.forEach { codec ->
                            val selected = settings.videoCodec == codec
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.primaryContainer else Color.Transparent)
                                    .tactileClick { viewModel.setVideoCodec(codec) }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = codec.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
                                )
                            }
                        }
                    }

                    VideoQualityProfile.entries.forEach { profile ->
                        QualityPresetCard(
                            title = profile.title,
                            badge = profile.shortChip,
                            detail = profile.formattedSubtitle(settings.videoCodec, settings.audioProfile),
                            selected = settings.videoProfile == profile,
                            onClick = {
                                viewModel.setVideoProfile(profile)
                                showQualitySheet = false
                            }
                        )
                    }
                } else {
                    AudioProfile.entries.forEach { profile ->
                        QualityPresetCard(
                            title = profile.title,
                            badge = profile.shortChip,
                            detail = profile.subtitle,
                            selected = settings.audioProfile == profile,
                            onClick = {
                                viewModel.setAudioProfile(profile)
                                showQualitySheet = false
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun LiveCameraPreviewCard(
    lens: CameraLensPreference,
    videoProfile: VideoQualityProfile,
    codecBadge: String,
    zoomState: CameraZoomState,
    isRecording: Boolean,
    pulseAlpha: Float,
    sessionSec: Long,
    currentBytes: Long,
    ringSamples: FloatArray,
    ringCursor: Int,
    waveformTick: Int,
    previewMetrics: PreviewBufferMetrics,
    onZoomChange: (Float) -> Unit,
    onHidePreview: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors

    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var activeSurfaceTexture by remember { mutableStateOf<SurfaceTexture?>(null) }

    // Restart standby viewfinder cleanly when user flips Rear <-> Front or changes resolution before recording
    LaunchedEffect(lens, videoProfile, isRecording, activeSurfaceTexture) {
        val st = activeSurfaceTexture ?: return@LaunchedEffect
        if (!isRecording) {
            CameraPreviewHub.startOrRestartStandbyPreview(context, lens, st, videoProfile)
        }
    }

    LaunchedEffect(previewMetrics, textureViewRef) {
        textureViewRef?.let { tv ->
            applyCenterCropTransform(tv, previewMetrics)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeSurfaceTexture?.let { CameraPreviewHub.detachUiSurfaceTextureSync(it) }
            CameraPreviewHub.stopStandbyPreviewSync()
        }
    }

    val scope = rememberCoroutineScope()
    var currentZoomRef by remember { mutableStateOf(zoomState.currentZoom) }
    val zoomAnimatable = remember { Animatable(zoomState.currentZoom) }
    var zoomAnimJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(zoomState.currentZoom) {
        currentZoomRef = zoomState.currentZoom
    }

    fun animateToZoomPreset(targetZoom: Float) {
        val clamped = targetZoom.coerceIn(zoomState.minZoom, zoomState.maxZoom)
        zoomAnimJob?.cancel()
        zoomAnimJob = scope.launch {
            zoomAnimatable.snapTo(currentZoomRef)
            zoomAnimatable.animateTo(
                targetValue = clamped,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
            ) {
                currentZoomRef = value
                onZoomChange(value)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xFF070B12))
            .border(1.dp, colors.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(26.dp))
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    textureViewRef = this
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                            activeSurfaceTexture = st
                            applyCenterCropTransform(this@apply, previewMetrics)
                            CameraPreviewHub.attachUiSurfaceTexture(st)
                            if (!isRecording) {
                                CameraPreviewHub.startOrRestartStandbyPreview(ctx, lens, st, videoProfile)
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                            applyCenterCropTransform(this@apply, previewMetrics)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            activeSurfaceTexture = null
                            CameraPreviewHub.detachUiSurfaceTextureSync(st)
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Dedicated multi-touch pinch-to-zoom layer ABOVE TextureView (never fights HorizontalPager single-finger swipes!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(zoomState.minZoom, zoomState.maxZoom) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2) {
                                zoomAnimJob?.cancel()
                                val zoomChange = event.calculateZoom()
                                if (zoomChange != 1f && zoomChange.isFinite()) {
                                    val next = (currentZoomRef * zoomChange)
                                        .coerceIn(zoomState.minZoom, zoomState.maxZoom)
                                    currentZoomRef = next
                                    onZoomChange(next)
                                }
                                event.changes.forEach { change ->
                                    if (change.pressed) change.consume()
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        )

        // Top HUD Overlay: High-contrast crimson REC badge when active + Hide Preview button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = if (isRecording) semantics.recordRed else Color.Black.copy(alpha = 0.62f),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (isRecording) Color.White.copy(alpha = pulseAlpha.coerceIn(0.4f, 1f))
                                else semantics.verifiedGreen
                            )
                    )
                    Text(
                        text = if (isRecording) {
                            "REC  ${formatDurationClock(sessionSec)}"
                        } else {
                            "${lens.label} • Ready"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            Surface(
                color = Color.Black.copy(alpha = 0.62f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .tactileClick { onHidePreview() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = "Hide preview",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Hide",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }

        // Bottom HUD Column: Sleek Quick-Zoom Bar + Resolution/Codec/VU Strip
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (zoomState.maxZoom > 1.05f) {
                val quickStops = remember(zoomState.minZoom, zoomState.maxZoom) {
                    buildList {
                        if (zoomState.minZoom <= 0.75f) add(0.6f.coerceAtLeast(zoomState.minZoom))
                        add(1f)
                        if (zoomState.maxZoom >= 2f) add(2f)
                        if (zoomState.maxZoom >= 4f) add(4f)
                    }
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.56f),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.border(
                        0.8.dp,
                        Color.White.copy(alpha = 0.22f),
                        RoundedCornerShape(20.dp)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        quickStops.forEach { stop ->
                            val isNear = kotlin.math.abs(zoomState.currentZoom - stop) < 0.15f
                            val label = if (isNear && kotlin.math.abs(zoomState.currentZoom - stop) > 0.04f) {
                                String.format(java.util.Locale.US, "%.1fx", zoomState.currentZoom)
                            } else if (stop == stop.toInt().toFloat()) {
                                "${stop.toInt()}x"
                            } else {
                                String.format(java.util.Locale.US, "%.1fx", stop)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isNear) Color.White else Color.Transparent)
                                    .tactileClick { animateToZoomPreset(stop) }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isNear) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isNear) Color.Black else Color.White
                                )
                            }
                        }
                        val matchesAnyStop = quickStops.any { kotlin.math.abs(zoomState.currentZoom - it) < 0.15f }
                        if (!matchesAnyStop) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.primary)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = String.format(java.util.Locale.US, "%.1fx", zoomState.currentZoom),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onPrimary
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                color = Color.Black.copy(alpha = 0.62f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isRecording) {
                            "${videoProfile.shortChip} • ${formatBytesCompact(currentBytes)}"
                        } else {
                            "${videoProfile.shortChip} • $codecBadge"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )

                    CompactVuStrip(
                        ringSamples = ringSamples,
                        ringCursor = ringCursor,
                        tick = waveformTick,
                        isRecording = isRecording,
                        activeColor = if (isRecording) semantics.recordRed else Color.White.copy(alpha = 0.4f),
                        modifier = Modifier
                            .width(74.dp)
                            .height(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Dedicated high-visibility Video Stage Card shown whenever Video mode has Camera Preview turned OFF.
 * Unmistakably highlights active background/screen-saver video recording with a pulsing crimson border,
 * bold REC VIDEO badge, active lens & resolution chips, tabular timer, live MB counter, and audio VU strip.
 */
@Composable
private fun StealthVideoStageCard(
    isRecording: Boolean,
    lens: CameraLensPreference,
    videoProfile: VideoQualityProfile,
    codecBadge: String,
    sessionSec: Long,
    currentBytes: Long,
    pulseAlpha: Float,
    ringSamples: FloatArray,
    ringCursor: Int,
    waveformTick: Int,
    audioInterrupted: Boolean,
    onShowPreview: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors

    val borderWidth = if (isRecording) 2.6.dp else 1.dp
    val borderColor = if (isRecording) {
        semantics.recordRed.copy(alpha = pulseAlpha.coerceIn(0.45f, 1f))
    } else {
        colors.outlineVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(borderWidth, borderColor, RoundedCornerShape(26.dp)),
        color = if (isRecording) semantics.recordRedContainer.copy(alpha = 0.24f) else colors.surfaceContainerLow,
        shape = RoundedCornerShape(26.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isRecording) {
                Box(
                    modifier = Modifier
                        .size(230.dp)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    semantics.recordRed.copy(alpha = pulseAlpha * 0.22f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // High-contrast top status pill
                Surface(
                    color = if (isRecording) semantics.recordRed else colors.surfaceContainerHigh,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isRecording) Color.White.copy(alpha = pulseAlpha.coerceIn(0.4f, 1f))
                                    else colors.primary
                                )
                        )
                        Text(
                            text = if (isRecording) {
                                "REC VIDEO • PREVIEW HIDDEN"
                            } else {
                                "VIDEO READY • PREVIEW OFF"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isRecording) Color.White else colors.onSurface
                        )
                    }
                }

                // Active Camera & Resolution Chips
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpecMiniChip("${lens.label} Camera")
                    SpecMiniChip(videoProfile.shortChip)
                    SpecMiniChip(codecBadge)
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Large Tabular Timer
                Text(
                    text = formatDurationClock(sessionSec),
                    style = TextStyle(
                        fontSize = 58.sp,
                        fontWeight = FontWeight.Light,
                        fontFeatureSettings = "tnum",
                        letterSpacing = (-1.5).sp
                    ),
                    color = colors.onBackground
                )

                if (isRecording) {
                    Text(
                        text = formatBytesCompact(currentBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = semantics.recordRed
                    )
                }

                MirroredWaveformCanvas(
                    ringSamples = ringSamples,
                    ringCursor = ringCursor,
                    tick = waveformTick,
                    isRecording = isRecording,
                    activeColor = if (audioInterrupted) semantics.warningAmber else semantics.recordRed,
                    idleColor = colors.outlineVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 8.dp)
                )

                Surface(
                    color = colors.primaryContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .semantics {
                            contentDescription = "Show preview"
                            role = Role.Button
                        }
                        .tactileClick { onShowPreview() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = colors.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Show Live Preview",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpecMiniChip(text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun AudioWaveformStage(
    isRecording: Boolean,
    audioProfile: AudioProfile,
    sessionSec: Long,
    currentBytes: Long,
    pulseAlpha: Float,
    ringSamples: FloatArray,
    ringCursor: Int,
    waveformTick: Int,
    audioInterrupted: Boolean
) {
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors
    val isDark = AppTheme.isDark

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val glowColor = if (isRecording) {
            semantics.recordRed.copy(alpha = pulseAlpha * 0.22f)
        } else {
            colors.primary.copy(alpha = if (isDark) 0.08f else 0.12f)
        }
        Box(
            modifier = Modifier
                .size(270.dp)
                .background(Brush.radialGradient(listOf(glowColor, Color.Transparent)))
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                color = if (isRecording) semantics.recordRed else colors.surfaceContainerHigh,
                shape = RoundedCornerShape(20.dp),
                modifier = if (!isRecording) {
                    Modifier.border(1.dp, colors.outlineVariant.copy(alpha = 0.85f), RoundedCornerShape(20.dp))
                } else Modifier
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (isRecording) Color.White.copy(alpha = pulseAlpha.coerceIn(0.4f, 1f))
                                else colors.primary
                            )
                    )
                    Text(
                        text = if (isRecording) "REC AUDIO • ${audioProfile.shortChip}" else "Audio Ready • ${audioProfile.shortChip}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isRecording) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isRecording) Color.White else colors.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = formatDurationClock(sessionSec),
                style = TextStyle(
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Light,
                    fontFeatureSettings = "tnum",
                    letterSpacing = (-1.5).sp
                ),
                color = colors.onBackground
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = if (isRecording) formatBytesCompact(currentBytes) else "",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.height(18.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))

            MirroredWaveformCanvas(
                ringSamples = ringSamples,
                ringCursor = ringCursor,
                tick = waveformTick,
                isRecording = isRecording,
                activeColor = if (audioInterrupted) semantics.warningAmber else colors.primary,
                idleColor = colors.outline.copy(alpha = if (isDark) 0.55f else 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .padding(horizontal = 6.dp)
            )
        }
    }
}

@Composable
private fun CompactVuStrip(
    ringSamples: FloatArray,
    ringCursor: Int,
    tick: Int,
    isRecording: Boolean,
    activeColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        @Suppress("UNUSED_VARIABLE")
        val frame = tick
        val barCount = 12
        val gap = 2.5.dp.toPx()
        val barW = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(2.dp.toPx())
        val cy = size.height / 2f
        val rad = CornerRadius(barW / 2f, barW / 2f)
        val total = ringSamples.size

        for (i in 0 until barCount) {
            val sampleIdx = ((ringCursor - barCount + i) % total + total) % total
            val amp = if (isRecording) ringSamples[sampleIdx].coerceIn(0.12f, 1f) else 0.18f
            val h = (size.height * amp).coerceAtLeast(3.dp.toPx())
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(i * (barW + gap), cy - h / 2f),
                size = Size(barW, h),
                cornerRadius = rad
            )
        }
    }
}

private fun applyCenterCropTransform(view: TextureView, metrics: PreviewBufferMetrics) {
    val viewW = view.width.toFloat()
    val viewH = view.height.toFloat()
    if (viewW <= 0f || viewH <= 0f || metrics.bufferWidth <= 0 || metrics.bufferHeight <= 0) return

    val rotated = metrics.sensorOrientation == 90 || metrics.sensorOrientation == 270
    val contentW = if (rotated) metrics.bufferHeight.toFloat() else metrics.bufferWidth.toFloat()
    val contentH = if (rotated) metrics.bufferWidth.toFloat() else metrics.bufferHeight.toFloat()

    val viewRatio = viewW / viewH
    val contentRatio = contentW / contentH

    val scaleX: Float
    val scaleY: Float
    if (contentRatio > viewRatio) {
        scaleX = contentRatio / viewRatio
        scaleY = 1f
    } else {
        scaleX = 1f
        scaleY = viewRatio / contentRatio
    }

    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
    view.setTransform(matrix)
}

@Composable
private fun MirroredWaveformCanvas(
    ringSamples: FloatArray,
    ringCursor: Int,
    tick: Int,
    isRecording: Boolean,
    activeColor: Color,
    idleColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        @Suppress("UNUSED_VARIABLE")
        val frame = tick
        val count = ringSamples.size
        val gap = 4.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(3.dp.toPx())
        val centerY = size.height / 2f
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)

        for (i in 0 until count) {
            val idx = (ringCursor + i) % count
            val amp = if (isRecording) ringSamples[idx].coerceIn(0.06f, 1f) else 0f
            val barHeight = if (isRecording) {
                8.dp.toPx() + amp * (size.height - 10.dp.toPx())
            } else {
                5.dp.toPx()
            }
            val x = i * (barWidth + gap)
            val top = centerY - (barHeight / 2f)
            val alpha = if (isRecording) (0.45f + 0.55f * (i.toFloat() / count)) else 0.7f
            drawRoundRect(
                color = if (isRecording) activeColor.copy(alpha = alpha) else idleColor.copy(alpha = alpha),
                topLeft = Offset(x, top),
                size = Size(barWidth, barHeight),
                cornerRadius = radius
            )
        }
    }
}

@Composable
private fun AudioVideoModeBar(
    selected: CaptureMode,
    isRecording: Boolean,
    onSelect: (CaptureMode) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors
    val isDark = AppTheme.isDark
    val options = listOf(
        Triple(CaptureMode.AUDIO, Icons.Rounded.Mic, "Audio"),
        Triple(CaptureMode.VIDEO, Icons.Rounded.Videocam, "Video")
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                colors.outlineVariant.copy(alpha = 0.85f),
                RoundedCornerShape(28.dp)
            ),
        color = if (isDark) colors.surfaceContainerLow else colors.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        shadowElevation = if (isDark) 0.dp else 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            for ((mode, icon, label) in options) {
                val isSelected = selected == mode
                val activeBg = if (isRecording && isSelected) {
                    semantics.recordRedContainer
                } else if (isSelected) {
                    colors.primaryContainer
                } else {
                    Color.Transparent
                }
                val activeFg = if (isRecording && isSelected) {
                    semantics.recordRed
                } else if (isSelected) {
                    colors.onPrimaryContainer
                } else {
                    colors.onSurface.copy(alpha = if (isDark) 0.72f else 0.78f)
                }
                val bg by animateColorAsState(activeBg, label = "modeBg")
                val fg by animateColorAsState(activeFg, label = "modeFg")

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(bg)
                        .tactileClick { onSelect(mode) }
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)
                ) {
                    Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun TactileShutterButton(
    isRecording: Boolean,
    isVideoMode: Boolean,
    ringColor: Color,
    shutterColor: Color,
    pulseAlpha: Float,
    onClick: () -> Unit
) {
    val innerSize by animateDpAsState(
        targetValue = if (isRecording) 30.dp else 66.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "shutterSize"
    )
    val innerRadius by animateDpAsState(
        targetValue = if (isRecording) 10.dp else 33.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "shutterRadius"
    )

    Box(
        modifier = Modifier
            .size(88.dp)
            .semantics {
                contentDescription = if (isRecording) "Stop recording" else "Start recording"
                role = Role.Button
            }
            .clip(CircleShape)
            .background(if (isRecording) shutterColor.copy(alpha = pulseAlpha * 0.28f) else Color.Transparent)
            .padding(4.dp)
            .clip(CircleShape)
            .border(3.dp, ringColor.copy(alpha = 0.88f), CircleShape)
            .tactileClick(pressedScale = 0.90f, hapticType = HapticFeedbackType.LongPress, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(innerSize)
                .clip(RoundedCornerShape(innerRadius))
                .background(shutterColor),
            contentAlignment = Alignment.Center
        ) {
            if (!isRecording && isVideoMode) {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun DockActionButton(
    icon: ImageVector,
    label: String,
    contentDesc: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isDark = AppTheme.isDark
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.width(72.dp)
    ) {
        Surface(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .border(1.dp, colors.outlineVariant.copy(alpha = if (isDark) 0.85f else 1f), CircleShape)
                .tactileClick(onClick = onClick),
            color = if (isDark) colors.surfaceContainerHigh else colors.surfaceContainerLowest,
            shape = CircleShape,
            shadowElevation = if (isDark) 0.dp else 2.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDesc,
                    tint = if (highlighted) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isDark) colors.onSurfaceVariant else colors.onSurface.copy(alpha = 0.82f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QualityPresetCard(
    title: String,
    badge: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick),
        color = if (selected) colors.primaryContainer.copy(alpha = 0.45f) else colors.surfaceContainer,
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Surface(
                        color = if (selected) colors.primary else colors.surfaceContainerHighest,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
