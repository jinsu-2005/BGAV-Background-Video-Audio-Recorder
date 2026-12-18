/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.evidencerecorder.app.data.FolderLayoutSpec
import com.evidencerecorder.app.data.MediaClipMetadata
import com.evidencerecorder.app.data.RecordedFileItem
import com.evidencerecorder.app.ui.MainViewModel
import com.evidencerecorder.app.ui.components.formatBytesCompact
import com.evidencerecorder.app.ui.components.formatDurationClock
import com.evidencerecorder.app.ui.components.tactileClick
import com.evidencerecorder.app.ui.theme.AppTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MediaFilter(val label: String) {
    ALL("All"),
    VIDEO("Video"),
    AUDIO("Audio")
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingsScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors

    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val storageSnapshot by viewModel.storageSnapshot.collectAsStateWithLifecycle()

    var filter by remember { mutableStateOf(MediaFilter.ALL) }
    var playingItem by remember { mutableStateOf<RecordedFileItem?>(null) }
    var fullscreenVideo by remember { mutableStateOf(false) }

    // Multi-Select state (Long-press any card -> Select All / Batch Share / Batch Delete / Modern Rename)
    var selectedPaths by remember { mutableStateOf(emptySet<String>()) }
    var renameTarget by remember { mutableStateOf<RecordedFileItem?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var detailsTarget by remember { mutableStateOf<RecordedFileItem?>(null) }
    var detailsMeta by remember { mutableStateOf<MediaClipMetadata?>(null) }
    var deleteTargets by remember { mutableStateOf<List<RecordedFileItem>>(emptyList()) }

    LaunchedEffect(detailsTarget?.path) {
        val target = detailsTarget
        detailsMeta = if (target != null) viewModel.recordingsRepo.getClipMetadata(target) else null
    }

    val inSelectionMode = selectedPaths.isNotEmpty()
    BackHandler(enabled = inSelectionMode) {
        selectedPaths = emptySet()
    }

    // System-locale Date & Time formatters (respects Android 12h/24h & regional date format!)
    val systemTimeFormat = remember(context) { DateFormat.getTimeFormat(context) }
    val systemDateFormat = remember(context) { DateFormat.getMediumDateFormat(context) }
    val isoFolderParser = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }

    var activePlayer by remember { mutableStateOf<ExoPlayer?>(null) }

    LaunchedEffect(playingItem?.path) {
        val item = playingItem
        if (item != null) {
            val player = activePlayer ?: ExoPlayer.Builder(context).build().also { activePlayer = it }
            val mediaUri = item.contentUri?.let(Uri::parse) ?: Uri.fromFile(item.file)
            player.setMediaItem(MediaItem.fromUri(mediaUri))
            player.prepare()
            player.playWhenReady = true
        } else {
            fullscreenVideo = false
            activePlayer?.release()
            activePlayer = null
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        fullscreenVideo = false
        playingItem = null
        activePlayer?.release()
        activePlayer = null
    }

    DisposableEffect(Unit) {
        onDispose {
            activePlayer?.release()
            activePlayer = null
        }
    }

    val filtered = remember(recordings, filter) {
        when (filter) {
            MediaFilter.ALL -> recordings
            MediaFilter.VIDEO -> recordings.filter { it.isVideo }
            MediaFilter.AUDIO -> recordings.filter { !it.isVideo }
        }
    }

    // Prune stale selections if files were deleted externally
    LaunchedEffect(filtered) {
        if (selectedPaths.isNotEmpty()) {
            val valid = filtered.map { it.path }.toSet()
            val cleaned = selectedPaths.intersect(valid)
            if (cleaned.size != selectedPaths.size) selectedPaths = cleaned
        }
    }

    val selectedItems = remember(filtered, selectedPaths) {
        filtered.filter { it.path in selectedPaths }
    }

    val groupedByDate = remember(filtered) {
        filtered.groupBy { it.dateFolder }
            .entries
            .sortedByDescending { it.key }
    }

    val todayIso = remember { FolderLayoutSpec.dateFolderName(System.currentTimeMillis()) }
    val glassBorder = Brush.verticalGradient(listOf(semantics.glassBorderTop, semantics.glassBorderBottom))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        // Header morphs smoothly between standard Title + Filter and Glass Contextual Multi-Select Bar
        AnimatedContent(
            targetState = inSelectionMode,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "filesTopBar"
        ) { selecting ->
            if (selecting) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, glassBorder, RoundedCornerShape(18.dp)),
                    color = colors.primaryContainer.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { selectedPaths = emptySet() }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel selection",
                                    tint = colors.onPrimaryContainer
                                )
                            }
                            Text(
                                text = "${selectedItems.size} selected",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onPrimaryContainer
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val allSelected = filtered.isNotEmpty() && selectedPaths.size == filtered.size
                            IconButton(onClick = {
                                selectedPaths = if (allSelected) emptySet() else filtered.map { it.path }.toSet()
                            }) {
                                Icon(
                                    imageVector = Icons.Rounded.SelectAll,
                                    contentDescription = if (allSelected) "Deselect all" else "Select all",
                                    tint = colors.onPrimaryContainer
                                )
                            }
                            if (selectedItems.size == 1) {
                                IconButton(onClick = {
                                    val target = selectedItems.first()
                                    renameTarget = target
                                    renameInput = target.name.substringBeforeLast('.')
                                    selectedPaths = emptySet()
                                }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Rename",
                                        tint = colors.onPrimaryContainer
                                    )
                                }
                            }
                            IconButton(onClick = {
                                shareRecordingFiles(context, selectedItems)
                            }) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "Share selected",
                                    tint = colors.onPrimaryContainer
                                )
                            }
                            IconButton(onClick = {
                                deleteTargets = selectedItems
                            }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete selected",
                                    tint = semantics.recordRed
                                )
                            }
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Recordings",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.onBackground
                    )
                    Text(
                        text = storageSnapshot.folderDisplayPath,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MediaFilter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label) }
                )
            }
        }

        // Inline Upright Cinema Player
        if (playingItem != null && activePlayer != null && !fullscreenVideo) {
            val current = playingItem!!
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, glassBorder, RoundedCornerShape(18.dp)),
                color = colors.surfaceContainer,
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = current.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatDisplayDate(current.dateFolder, todayIso, isoFolderParser, systemDateFormat)} • ${if (current.isVideo) "Video" else "Audio"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        if (current.isVideo) {
                            IconButton(
                                onClick = { fullscreenVideo = true },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Fullscreen,
                                    contentDescription = "Fullscreen video",
                                    tint = colors.primary
                                )
                            }
                        }
                        IconButton(onClick = { playingItem = null }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close player", tint = colors.onSurfaceVariant)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = activePlayer
                                useController = true
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setBackgroundColor(android.graphics.Color.parseColor("#070A10"))
                            }
                        },
                        update = { pv ->
                            if (pv.player !== activePlayer) pv.player = activePlayer
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (current.isVideo) 248.dp else 88.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF070A10))
                    )
                }
            }
        }

        if (groupedByDate.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(colors.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Text(
                        text = if (recordings.isEmpty()) "No recordings yet" else "No matching files",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onBackground
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for ((dateKey, itemsForDate) in groupedByDate) {
                    item(key = "header_$dateKey") {
                        val displayHeader = remember(dateKey) {
                            formatDisplayDate(dateKey, todayIso, isoFolderParser, systemDateFormat)
                        }
                        Text(
                            text = displayHeader,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
                        )
                    }
                    items(itemsForDate, key = { it.path }) { item ->
                        val isSelected = item.path in selectedPaths
                        RecordingFileCard(
                            item = item,
                            isPlaying = playingItem?.path == item.path,
                            inSelectionMode = inSelectionMode,
                            isSelected = isSelected,
                            systemTimeFormat = systemTimeFormat,
                            viewModel = viewModel,
                            onCardTap = {
                                if (inSelectionMode) {
                                    selectedPaths = if (isSelected) selectedPaths - item.path else selectedPaths + item.path
                                } else {
                                    playingItem = if (playingItem?.path == item.path) null else item
                                }
                            },
                            onCardLongPress = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                selectedPaths = if (isSelected) selectedPaths - item.path else selectedPaths + item.path
                            },
                            onShare = { shareRecordingFiles(context, listOf(item)) },
                            onRename = {
                                renameTarget = item
                                renameInput = item.name.substringBeforeLast('.')
                            },
                            onDetails = { detailsTarget = item },
                            onDelete = { deleteTargets = listOf(item) }
                        )
                    }
                }
            }
        }
    }

    // Edge-to-Edge Fullscreen Video Preview Cinema Dialog
    if (fullscreenVideo && playingItem?.isVideo == true && activePlayer != null) {
        val current = playingItem!!
        Dialog(
            onDismissRequest = { fullscreenVideo = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = activePlayer
                            useController = true
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setBackgroundColor(android.graphics.Color.BLACK)
                        }
                    },
                    update = { pv ->
                        if (pv.player !== activePlayer) pv.player = activePlayer
                    },
                    modifier = Modifier.fillMaxSize()
                )

                Surface(
                    color = Color.Black.copy(alpha = 0.62f),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = current.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .width(160.dp)
                                .padding(start = 8.dp)
                        )
                        IconButton(onClick = { fullscreenVideo = false }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.FullscreenExit,
                                contentDescription = "Exit fullscreen",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    }

    // Modern Material 3 Rename Bottom Sheet
    renameTarget?.let { target ->
        val ext = target.name.substringAfterLast('.', if (target.isVideo) "mp4" else "m4a")
        val originalBase = target.name.substringBeforeLast('.')
        val sanitizedName = renameInput.replace(Regex("[/\\\\:*?\"<>|]"), "").trim()
        val canSave = sanitizedName.isNotEmpty() && sanitizedName != originalBase
        val renameSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { renameTarget = null },
            sheetState = renameSheetState,
            containerColor = colors.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (target.isVideo) Icons.Rounded.Videocam else Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = colors.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text("Rename Recording", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
                        Text(
                            text = "${if (target.isVideo) "Video" else "Audio"} • ${formatBytesCompact(target.sizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { next ->
                        if (next.length <= 80) {
                            renameInput = next.replace(Regex("[/\\\\:*?\"<>|]"), "")
                        }
                    },
                    singleLine = true,
                    label = { Text("File name") },
                    supportingText = {
                        Text(
                            text = if (sanitizedName.isEmpty()) {
                                "Enter a file name"
                            } else {
                                "Saved as $sanitizedName.$ext"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    suffix = {
                        Text(
                            text = ".$ext",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary
                        )
                    },
                    trailingIcon = {
                        if (renameInput.isNotEmpty()) {
                            IconButton(onClick = { renameInput = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { renameTarget = null },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Cancel") }
                    Button(
                        enabled = canSave,
                        onClick = {
                            if (playingItem?.path == target.path) playingItem = null
                            viewModel.renameRecording(target, sanitizedName)
                            renameTarget = null
                        },
                        modifier = Modifier.weight(1.2f),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Save Name") }
                }
            }
        }
    }

    // File Details Dialog
    detailsTarget?.let { target ->
        val dateText = formatDisplayDate(target.dateFolder, todayIso, isoFolderParser, systemDateFormat)
        val timeText = systemTimeFormat.format(Date(target.lastModifiedMs))
        val durationText = detailsMeta?.durationMs?.takeIf { it > 0L }?.let {
            formatDurationClock((it + 500L) / 1000L)
        }
        val resolutionText = detailsMeta?.resolutionBadge

        AlertDialog(
            onDismissRequest = { detailsTarget = null },
            title = { Text("File Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DetailInfoLine("Name", target.name)
                    DetailInfoLine("Type", if (target.isVideo) "Video (MP4)" else "Audio (M4A)")
                    DetailInfoLine("Size", formatBytesCompact(target.sizeBytes))
                    if (durationText != null) {
                        DetailInfoLine("Duration", durationText)
                    }
                    if (resolutionText != null) {
                        DetailInfoLine("Resolution", resolutionText)
                    }
                    DetailInfoLine("Recorded", "$dateText • $timeText")
                    DetailInfoLine("Location", target.file.parent ?: storageSnapshot.folderDisplayPath)
                }
            },
            confirmButton = {
                TextButton(onClick = { detailsTarget = null }) { Text("Done") }
            }
        )
    }

    // Single or Batch Delete Confirmation Dialog
    if (deleteTargets.isNotEmpty()) {
        val count = deleteTargets.size
        AlertDialog(
            onDismissRequest = { deleteTargets = emptyList() },
            title = { Text(if (count == 1) "Delete Recording?" else "Delete $count Recordings?") },
            text = {
                Text(
                    if (count == 1) "Permanently remove ${deleteTargets.first().name} from storage?"
                    else "Permanently remove $count selected files from device storage?"
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = semantics.recordRed),
                    onClick = {
                        val pathsToDrop = deleteTargets.map { it.path }.toSet()
                        if (playingItem?.path in pathsToDrop) playingItem = null
                        if (count == 1) {
                            viewModel.deleteRecording(deleteTargets.first())
                        } else {
                            viewModel.deleteRecordings(deleteTargets)
                        }
                        selectedPaths = selectedPaths - pathsToDrop
                        deleteTargets = emptyList()
                    }
                ) { Text(if (count == 1) "Delete" else "Delete All") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargets = emptyList() }) { Text("Cancel") }
            }
        )
    }
}

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecordingFileCard(
    item: RecordedFileItem,
    isPlaying: Boolean,
    inSelectionMode: Boolean,
    isSelected: Boolean,
    systemTimeFormat: java.text.DateFormat,
    viewModel: MainViewModel,
    onCardTap: () -> Unit,
    onCardLongPress: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors
    var clipMeta by remember(item.path, item.lastModifiedMs) { mutableStateOf<MediaClipMetadata?>(null) }
    var videoThumb by remember(item.path, item.lastModifiedMs) { mutableStateOf<Bitmap?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(item.path, item.lastModifiedMs) {
        clipMeta = viewModel.recordingsRepo.getClipMetadata(item)
        if (item.isVideo) {
            videoThumb = viewModel.recordingsRepo.getVideoThumbnail(item)
        }
    }

    // Respects user's Android System 12-hour / 24-hour clock format!
    val timeStr = remember(item.lastModifiedMs, systemTimeFormat) {
        systemTimeFormat.format(Date(item.lastModifiedMs))
    }
    val durationPart = clipMeta?.durationMs?.takeIf { it > 0L }?.let {
        " • ${formatDurationClock((it + 500L) / 1000L)}"
    } ?: ""

    val borderColor = when {
        isSelected -> colors.primary
        isPlaying -> colors.primary.copy(alpha = 0.7f)
        else -> semantics.glassBorderBottom
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(
                width = if (isSelected || isPlaying) 1.5.dp else 0.8.dp,
                color = borderColor,
                shape = RoundedCornerShape(18.dp)
            )
            .combinedClickable(
                onClick = onCardTap,
                onLongClick = onCardLongPress
            ),
        color = when {
            isSelected -> colors.primaryContainer.copy(alpha = 0.42f)
            isPlaying -> colors.surfaceContainerHigh
            else -> colors.surfaceContainerLow
        },
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (inSelectionMode) {
                Icon(
                    imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (isSelected) "Selected" else "Not selected",
                    tint = if (isSelected) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(22.dp)
                )
            }

            if (item.isVideo) {
                Box(
                    modifier = Modifier
                        .width(86.dp)
                        .height(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0B1120)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = videoThumb
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Video preview ${item.name}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.24f))
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(if (isPlaying) colors.primary else Color.Black.copy(alpha = 0.62f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Stop" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    clipMeta?.resolutionBadge?.let { res ->
                        Surface(
                            color = Color.Black.copy(alpha = 0.68f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp)
                        ) {
                            Text(
                                text = res,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isPlaying) colors.primary else colors.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                        contentDescription = if (isPlaying) "Stop" else "Play",
                        tint = if (isPlaying) colors.onPrimary else colors.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$timeStr$durationPart • ${formatBytesCompact(item.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1
                )
            }

            if (!inSelectionMode) {
                IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share",
                        tint = colors.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More actions",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = colors.surfaceContainerHigh
                    ) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("File details") },
                            leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                menuExpanded = false
                                onDetails()
                            }
                        )
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                        DropdownMenuItem(
                            text = { Text("Delete", color = semantics.recordRed) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = semantics.recordRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailInfoLine(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurface
        )
    }
}

private fun formatDisplayDate(
    isoDateKey: String,
    todayIso: String,
    isoParser: SimpleDateFormat,
    systemDateFormat: java.text.DateFormat
): String {
    val parsed = runCatching { isoParser.parse(isoDateKey) }.getOrNull()
    val formatted = if (parsed != null) systemDateFormat.format(parsed) else isoDateKey
    return if (isoDateKey == todayIso) "Today • $formatted" else formatted
}

private fun shareRecordingFiles(context: Context, items: List<RecordedFileItem>) {
    if (items.isEmpty()) return
    runCatching {
        val uris = ArrayList<Uri>(items.size)
        for (item in items) {
            val uri = if (item.contentUri != null && !item.file.canRead()) {
                Uri.parse(item.contentUri)
            } else {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    item.file
                )
            }
            uris.add(uri)
        }

        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = items.first().mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val allVideo = items.all { it.isVideo }
            val allAudio = items.all { !it.isVideo }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = when {
                    allVideo -> "video/mp4"
                    allAudio -> "audio/mp4"
                    else -> "*/*"
                }
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(Intent.createChooser(intent, if (uris.size == 1) "Share Recording" else "Share ${uris.size} Recordings"))
    }
}
