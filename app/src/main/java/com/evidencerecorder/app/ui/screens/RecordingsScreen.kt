/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
@Composable
fun RecordingsScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors

    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val storageSnapshot by viewModel.storageSnapshot.collectAsStateWithLifecycle()

    var filter by remember { mutableStateOf(MediaFilter.ALL) }
    var playingItem by remember { mutableStateOf<RecordedFileItem?>(null) }
    var fullscreenVideo by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<RecordedFileItem?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<RecordedFileItem?>(null) }

    // RAM optimization: allocate ExoPlayer lazily ONLY while a clip is actively playing!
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

    val groupedByDate = remember(filtered) {
        filtered.groupBy { it.dateFolder }
            .entries
            .sortedByDescending { it.key }
    }

    val todayDate = remember { FolderLayoutSpec.dateFolderName(System.currentTimeMillis()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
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

        // Inline Upright Cinema Player (with 1-tap Fullscreen Video Preview expansion)
        if (playingItem != null && activePlayer != null && !fullscreenVideo) {
            val current = playingItem!!
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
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
                                text = "${current.dateFolder} / ${if (current.isVideo) "Video" else "Audio"}",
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
                        val headerText = if (dateKey == todayDate) "Today • $dateKey" else dateKey
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
                        )
                    }
                    items(itemsForDate, key = { it.path }) { item ->
                        RecordingFileCard(
                            item = item,
                            isPlaying = playingItem?.path == item.path,
                            viewModel = viewModel,
                            onTogglePlay = {
                                playingItem = if (playingItem?.path == item.path) null else item
                            },
                            onShare = { shareRecordingFile(context, item) },
                            onRename = {
                                renameTarget = item
                                renameInput = item.name.substringBeforeLast('.')
                            },
                            onDelete = { deleteTarget = item }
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

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename File") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (playingItem?.path == target.path) playingItem = null
                    viewModel.renameRecording(target, renameInput)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Recording?") },
            text = { Text("Permanently remove ${target.name} from storage?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = semantics.recordRed),
                    onClick = {
                        if (playingItem?.path == target.path) playingItem = null
                        viewModel.deleteRecording(target)
                        deleteTarget = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun RecordingFileCard(
    item: RecordedFileItem,
    isPlaying: Boolean,
    viewModel: MainViewModel,
    onTogglePlay: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var clipMeta by remember(item.path, item.lastModifiedMs) { mutableStateOf<MediaClipMetadata?>(null) }
    var videoThumb by remember(item.path, item.lastModifiedMs) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.path, item.lastModifiedMs) {
        clipMeta = viewModel.recordingsRepo.getClipMetadata(item)
        if (item.isVideo) {
            videoThumb = viewModel.recordingsRepo.getVideoThumbnail(item)
        }
    }

    val timeStr = remember(item.lastModifiedMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.lastModifiedMs))
    }
    val durationPart = clipMeta?.durationMs?.let { " • ${formatDurationClock(it / 1000L)}" } ?: ""

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isPlaying) Modifier.border(1.5.dp, colors.primary, RoundedCornerShape(16.dp))
                else Modifier
            ),
        color = if (isPlaying) colors.surfaceContainerHigh else colors.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.isVideo) {
                // Rich 86x56dp Live Frame Video Preview Thumbnail!
                Box(
                    modifier = Modifier
                        .width(86.dp)
                        .height(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0B1120))
                        .tactileClick(onClick = onTogglePlay),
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
                                .background(Color.Black.copy(alpha = 0.26f))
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
                // Crisp 48dp Audio Waveform Tile
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isPlaying) colors.primary else colors.primaryContainer)
                        .tactileClick(onClick = onTogglePlay),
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
                modifier = Modifier
                    .weight(1f)
                    .tactileClick(onClick = onTogglePlay),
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

            IconButton(onClick = onShare, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Share, contentDescription = "Share", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onRename, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Edit, contentDescription = "Rename", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = AppTheme.semanticColors.recordRed, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun shareRecordingFile(context: Context, item: RecordedFileItem) {
    runCatching {
        val uri = if (item.contentUri != null && !item.file.canRead()) {
            Uri.parse(item.contentUri)
        } else {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                item.file
            )
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Recording"))
    }
}
