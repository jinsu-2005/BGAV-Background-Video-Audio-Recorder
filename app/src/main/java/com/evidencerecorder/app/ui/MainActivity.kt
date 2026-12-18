/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evidencerecorder.app.recording.CaptureMode
import com.evidencerecorder.app.recording.LiveRecordingState
import com.evidencerecorder.app.ui.components.BgavDualCaptureGlyph
import com.evidencerecorder.app.ui.components.formatDurationClock
import com.evidencerecorder.app.ui.components.tactileClick
import com.evidencerecorder.app.ui.screens.PermissionNavigationHelper
import com.evidencerecorder.app.ui.screens.PermissionsOnboardingSheetContent
import com.evidencerecorder.app.ui.screens.RecordDashboardScreen
import com.evidencerecorder.app.ui.screens.RecordingsScreen
import com.evidencerecorder.app.ui.screens.SettingsScreen
import com.evidencerecorder.app.ui.theme.AppTheme
import com.evidencerecorder.app.ui.theme.EvidenceRecorderTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_START_VIDEO_FROM_EXTERNAL = "extra_start_video_from_external"
        const val EXTRA_SHORTCUT_ACTION = "bgav_shortcut_action"
    }

    private val viewModel: MainViewModel by viewModels()
    private val pendingExternalAction = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            EvidenceRecorderTheme(
                themeMode = settings.themeMode,
                useDynamicColor = settings.useDynamicColor
            ) {
                val isDark = AppTheme.isDark
                SideEffect {
                    val style = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }

                RecorderMainShell(
                    viewModel = viewModel,
                    pendingExternalAction = pendingExternalAction.value,
                    onExternalActionConsumed = { pendingExternalAction.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_START_VIDEO_FROM_EXTERNAL, false)) {
            intent.removeExtra(EXTRA_START_VIDEO_FROM_EXTERNAL)
            pendingExternalAction.value = "start_video"
            return
        }
        val shortcutAction = intent.getStringExtra(EXTRA_SHORTCUT_ACTION)
        if (!shortcutAction.isNullOrBlank()) {
            intent.removeExtra(EXTRA_SHORTCUT_ACTION)
            pendingExternalAction.value = shortcutAction
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecorderMainShell(
    viewModel: MainViewModel,
    pendingExternalAction: String?,
    onExternalActionConsumed: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    val uiMessage by viewModel.uiMessage.collectAsStateWithLifecycle()
    val liveState by viewModel.liveRecordingState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var permissionRefreshKey by remember { mutableIntStateOf(0) }
    var showSetupSheet by remember { mutableStateOf(false) }
    var blockedPermPrompt by remember { mutableStateOf<String?>(null) }

    var pendingStartMode by remember { mutableStateOf<CaptureMode?>(null) }
    var pendingSwitchMode by remember { mutableStateOf<CaptureMode?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        permissionRefreshKey++
        viewModel.refreshRecordings()
    }

    // Show guided first-install permissions setup only if core Mic or Camera isn't granted yet
    LaunchedEffect(settings.onboardingDismissed, permissionRefreshKey) {
        val micOk = PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.RECORD_AUDIO)
        val camOk = PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.CAMERA)
        if (!settings.onboardingDismissed && (!micOk || !camOk)) {
            showSetupSheet = true
        }
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        viewModel.markCorePermissionsRequested()
        permissionRefreshKey++
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.RECORD_AUDIO)
        val camGranted = results[Manifest.permission.CAMERA] == true ||
            PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.CAMERA)

        pendingStartMode?.let { mode ->
            pendingStartMode = null
            if (!micGranted) {
                if (PermissionNavigationHelper.isRuntimeDialogSuppressed(context, Manifest.permission.RECORD_AUDIO, true)) {
                    blockedPermPrompt = "Microphone access is turned off for BGAV Rec. Enable Microphone in App Settings to start recording."
                } else {
                    viewModel.postUiMessage("Microphone permission required")
                }
            } else if (mode.usesCamera && !camGranted) {
                if (PermissionNavigationHelper.isRuntimeDialogSuppressed(context, Manifest.permission.CAMERA, true)) {
                    blockedPermPrompt = "Camera access is turned off for BGAV Rec. Enable Camera in App Settings to record video."
                } else {
                    viewModel.postUiMessage("Camera permission required for video")
                }
            } else {
                viewModel.startRecording(mode)
            }
        }

        pendingSwitchMode?.let { mode ->
            pendingSwitchMode = null
            if (camGranted) {
                viewModel.selectMode(mode)
            } else if (PermissionNavigationHelper.isRuntimeDialogSuppressed(context, Manifest.permission.CAMERA, true)) {
                blockedPermPrompt = "Camera access is turned off for BGAV Rec. Enable Camera in App Settings to use Video mode."
            } else {
                viewModel.postUiMessage("Camera permission required for video")
            }
        }
    }

    fun requestStartWithPermissions(mode: CaptureMode) {
        val micMissing = !PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.RECORD_AUDIO)
        val camMissing = mode.usesCamera && !PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.CAMERA)

        if (micMissing && PermissionNavigationHelper.isRuntimeDialogSuppressed(
                context,
                Manifest.permission.RECORD_AUDIO,
                settings.corePermissionsRequestedOnce
            )
        ) {
            blockedPermPrompt = "Microphone permission is blocked. Open App Settings -> Permissions -> Microphone and select Allow."
            return
        }
        if (camMissing && PermissionNavigationHelper.isRuntimeDialogSuppressed(
                context,
                Manifest.permission.CAMERA,
                settings.corePermissionsRequestedOnce
            )
        ) {
            blockedPermPrompt = "Camera permission is blocked. Open App Settings -> Permissions -> Camera and select Allow."
            return
        }

        val needed = buildList {
            if (micMissing) add(Manifest.permission.RECORD_AUDIO)
            if (camMissing) add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.POST_NOTIFICATIONS) &&
                !PermissionNavigationHelper.isRuntimeDialogSuppressed(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                    settings.corePermissionsRequestedOnce
                )
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) {
            viewModel.startRecording(mode)
        } else {
            pendingStartMode = mode
            permissionsLauncher.launch(needed.toTypedArray())
        }
    }

    fun requestModeSwitchWithPermissions(mode: CaptureMode) {
        if (!mode.usesCamera || PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.CAMERA)) {
            viewModel.selectMode(mode)
        } else if (PermissionNavigationHelper.isRuntimeDialogSuppressed(
                context,
                Manifest.permission.CAMERA,
                settings.corePermissionsRequestedOnce
            )
        ) {
            blockedPermPrompt = "Camera permission is blocked. Open App Settings -> Permissions -> Camera and select Allow."
        } else {
            pendingSwitchMode = mode
            permissionsLauncher.launch(arrayOf(Manifest.permission.CAMERA))
        }
    }

    LaunchedEffect(pendingExternalAction) {
        val action = pendingExternalAction ?: return@LaunchedEffect
        onExternalActionConsumed()
        when (action) {
            "start_video" -> {
                pagerState.animateScrollToPage(0)
                if (liveState.isRecording) {
                    requestModeSwitchWithPermissions(CaptureMode.VIDEO)
                } else {
                    viewModel.selectMode(CaptureMode.VIDEO)
                    requestStartWithPermissions(CaptureMode.VIDEO)
                }
            }
            "start_audio" -> {
                pagerState.animateScrollToPage(0)
                if (liveState.isRecording) {
                    viewModel.selectMode(CaptureMode.AUDIO)
                } else {
                    viewModel.selectMode(CaptureMode.AUDIO)
                    requestStartWithPermissions(CaptureMode.AUDIO)
                }
            }
            "open_files" -> {
                pagerState.animateScrollToPage(1)
            }
        }
    }

    LaunchedEffect(uiMessage) {
        val msg = uiMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUiMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                AnimatedVisibility(
                    visible = liveState.isRecording && pagerState.currentPage != 0,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    FloatingMiniRecorderBar(
                        liveState = liveState,
                        onReturnToRecord = { scope.launch { pagerState.animateScrollToPage(0) } },
                        onStop = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.stopRecording()
                        }
                    )
                }

                BgavFloatingBottomDock(
                    currentPage = pagerState.currentPage,
                    isRecordingOffPage = liveState.isRecording && pagerState.currentPage != 0,
                    onSelectPage = { target ->
                        if (pagerState.currentPage != target) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch { pagerState.animateScrollToPage(target) }
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) { page ->
            when (page) {
                0 -> RecordDashboardScreen(
                    viewModel = viewModel,
                    isPageActive = pagerState.currentPage == 0,
                    onRequestStart = { mode -> requestStartWithPermissions(mode) },
                    onRequestModeSwitch = { mode -> requestModeSwitchWithPermissions(mode) },
                    onOpenFiles = { scope.launch { pagerState.animateScrollToPage(1) } }
                )
                1 -> RecordingsScreen(viewModel = viewModel)
                else -> SettingsScreen(
                    viewModel = viewModel,
                    permissionRefreshKey = permissionRefreshKey,
                    onOpenPermissionsSheet = { showSetupSheet = true }
                )
            }
        }
    }

    if (showSetupSheet) {
        val setupSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                showSetupSheet = false
                viewModel.dismissOnboarding()
            },
            sheetState = setupSheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            PermissionsOnboardingSheetContent(
                context = context,
                refreshKey = permissionRefreshKey,
                hasAllFiles = viewModel.hasAllFilesAccess(),
                coreRequestedOnceBefore = settings.corePermissionsRequestedOnce,
                onRequestSingleOrBatchPerm = { perms ->
                    permissionsLauncher.launch(perms)
                },
                onContinue = {
                    showSetupSheet = false
                    viewModel.dismissOnboarding()
                }
            )
        }
    }

    blockedPermPrompt?.let { message ->
        AlertDialog(
            onDismissRequest = { blockedPermPrompt = null },
            title = { Text("Enable Permission in Settings") },
            text = { Text(message) },
            confirmButton = {
                Button(onClick = {
                    blockedPermPrompt = null
                    PermissionNavigationHelper.openAppDetailsSettings(context)
                }) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { blockedPermPrompt = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun BgavFloatingBottomDock(
    currentPage: Int,
    isRecordingOffPage: Boolean,
    onSelectPage: (Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .border(1.dp, colors.outlineVariant.copy(alpha = 0.65f), RoundedCornerShape(28.dp)),
        color = colors.surfaceContainer,
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 3.dp,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Tab 0: Record (Dual Audio + Video Icon)
            DockTabPill(
                selected = currentPage == 0,
                label = "Record",
                contentDesc = "Record",
                modifier = Modifier.weight(1f),
                onClick = { onSelectPage(0) }
            ) { fg ->
                BadgedBox(
                    badge = {
                        if (isRecordingOffPage) {
                            Badge(containerColor = semantics.recordRed)
                        }
                    }
                ) {
                    BgavDualCaptureGlyph(
                        tint = fg,
                        accentTint = semantics.recordRed,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            // Tab 1: Files
            DockTabPill(
                selected = currentPage == 1,
                label = "Files",
                contentDesc = "Recordings",
                modifier = Modifier.weight(1f),
                onClick = { onSelectPage(1) }
            ) { fg ->
                Icon(
                    imageVector = if (currentPage == 1) Icons.Rounded.VideoLibrary else Icons.Outlined.VideoLibrary,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Tab 2: Settings (includes About at bottom)
            DockTabPill(
                selected = currentPage == 2,
                label = "Settings",
                contentDesc = "Settings",
                modifier = Modifier.weight(1f),
                onClick = { onSelectPage(2) }
            ) { fg ->
                Icon(
                    imageVector = if (currentPage == 2) Icons.Rounded.Tune else Icons.Outlined.Tune,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun DockTabPill(
    selected: Boolean,
    label: String,
    contentDesc: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    iconContent: @Composable (Color) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val pillBg by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else Color.Transparent,
        label = "dockPillBg"
    )
    val pillFg by animateColorAsState(
        targetValue = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        label = "dockPillFg"
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(pillBg)
            .semantics {
                contentDescription = contentDesc
                role = Role.Tab
            }
            .tactileClick(pressedScale = 0.95f, onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        iconContent(pillFg)
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = pillFg,
            maxLines = 1
        )
    }
}

@Composable
private fun FloatingMiniRecorderBar(
    liveState: LiveRecordingState,
    onReturnToRecord: () -> Unit,
    onStop: () -> Unit
) {
    val semantics = AppTheme.semanticColors
    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(liveState.isRecording) {
        while (liveState.isRecording) {
            nowElapsed = SystemClock.elapsedRealtime()
            delay(500L)
        }
    }
    val elapsedSec = if (liveState.sessionStartedElapsedMs > 0L) {
        ((nowElapsed - liveState.sessionStartedElapsedMs) / 1000L).coerceAtLeast(0L)
    } else 0L

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onReturnToRecord),
        color = semantics.recordRedContainer,
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(semantics.recordRed)
                )
                Column {
                    Text(
                        text = "${if (liveState.captureMode.usesCamera) "REC Video" else "REC Audio"} • ${formatDurationClock(elapsedSec)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = semantics.onRecordRedContainer
                    )
                    Text(
                        text = if (liveState.captureMode.usesCamera) {
                            "${liveState.videoProfile.shortChip} • ${liveState.cameraLens.label}"
                        } else {
                            liveState.audioProfile.shortChip
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = semantics.onRecordRedContainer.copy(alpha = 0.82f)
                    )
                }
            }
            IconButton(onClick = onStop) {
                Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = "Stop recording",
                    tint = semantics.recordRed
                )
            }
        }
    }
}
