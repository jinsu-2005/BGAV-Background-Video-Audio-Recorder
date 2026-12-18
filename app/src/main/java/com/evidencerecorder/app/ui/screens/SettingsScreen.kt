/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui.screens

import android.Manifest
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evidencerecorder.app.BuildConfig
import com.evidencerecorder.app.R
import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.config.AppThemeMode
import com.evidencerecorder.app.config.AudioProfile
import com.evidencerecorder.app.config.AutoSplitInterval
import com.evidencerecorder.app.config.SettingsRepository
import com.evidencerecorder.app.config.VideoCodecPreference
import com.evidencerecorder.app.config.VideoQualityProfile
import com.evidencerecorder.app.ui.MainViewModel
import com.evidencerecorder.app.ui.components.formatBytesCompact
import com.evidencerecorder.app.ui.components.tactileClick
import com.evidencerecorder.app.ui.theme.AppTheme
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    permissionRefreshKey: Int,
    onOpenPermissionsSheet: () -> Unit,
    onOpenAboutScreen: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val storage by viewModel.storageSnapshot.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors

    val canDrawOverlay = remember(permissionRefreshKey) { Settings.canDrawOverlays(context) }
    val corePermsReady = remember(permissionRefreshKey) {
        PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.RECORD_AUDIO) &&
            PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.CAMERA)
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.applyCustomSaveTreeUri(treeUri)
        }
    }

    var videoDropdownExpanded by remember { mutableStateOf(false) }
    var audioDropdownExpanded by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "title") {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onBackground
            )
        }

        // 1. Appearance
        item(key = "appearance") {
            SettingsGlassCard(title = "Appearance", icon = Icons.Rounded.Palette) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceContainerHigh)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val modes = listOf(
                            Triple(AppThemeMode.SYSTEM, Icons.Rounded.BrightnessAuto, "System"),
                            Triple(AppThemeMode.LIGHT, Icons.Rounded.LightMode, "Light"),
                            Triple(AppThemeMode.DARK, Icons.Rounded.DarkMode, "Dark")
                        )
                        for ((mode, icon, label) in modes) {
                            val active = settings.themeMode == mode
                            val bg by animateColorAsState(
                                if (active) colors.primaryContainer else Color.Transparent,
                                label = "themeBg"
                            )
                            val fg by animateColorAsState(
                                if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                label = "themeFg"
                            )
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                                    .tactileClick { viewModel.setThemeMode(mode) }
                                    .padding(vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    color = fg,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                        CleanSwitchRow(
                            title = "Wallpaper Dynamic Color",
                            checked = settings.useDynamicColor,
                            onCheckedChange = { viewModel.setUseDynamicColor(it) }
                        )
                    }
                }
            }
        }

        // 2. Quality Defaults (Dropdowns with Exact Dynamic MB/hr)
        item(key = "quality") {
            SettingsGlassCard(title = "Quality Defaults", icon = Icons.Rounded.HighQuality) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ExposedDropdownMenuBox(
                        expanded = videoDropdownExpanded,
                        onExpandedChange = { videoDropdownExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = settings.videoProfile.formattedDropdownLabel(settings.videoCodec, settings.audioProfile),
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            label = { Text("Default Video Quality") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = videoDropdownExpanded) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = videoDropdownExpanded,
                            onDismissRequest = { videoDropdownExpanded = false }
                        ) {
                            VideoQualityProfile.entries.forEach { profile ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = profile.formattedDropdownLabel(settings.videoCodec, settings.audioProfile),
                                            fontWeight = if (profile == settings.videoProfile) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        viewModel.setVideoProfile(profile)
                                        videoDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    ExposedDropdownMenuBox(
                        expanded = audioDropdownExpanded,
                        onExpandedChange = { audioDropdownExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = settings.audioProfile.dropdownLabel,
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            label = { Text("Default Audio Quality") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = audioDropdownExpanded) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = audioDropdownExpanded,
                            onDismissRequest = { audioDropdownExpanded = false }
                        ) {
                            AudioProfile.entries.forEach { profile ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = profile.dropdownLabel,
                                            fontWeight = if (profile == settings.audioProfile) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        viewModel.setAudioProfile(profile)
                                        audioDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Video Codec", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceContainerHigh)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            VideoCodecPreference.entries.forEach { codec ->
                                val active = settings.videoCodec == codec
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (active) colors.primaryContainer else Color.Transparent)
                                        .tactileClick { viewModel.setVideoCodec(codec) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = codec.shortBadge,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))

                    CleanSwitchRow(
                        title = "Show Camera Preview",
                        checked = settings.showVideoPreview,
                        onCheckedChange = { viewModel.setLivePreviewVisibility(it) }
                    )
                }
            }
        }

        // 3. Storage & Save Path
        item(key = "storage") {
            SettingsGlassCard(title = "Storage & Save Path", icon = Icons.Rounded.Storage) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Save Location", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                        Surface(
                            color = if (settings.hasCustomSavePath) colors.primaryContainer else colors.surfaceContainerHigh,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (settings.hasCustomSavePath) "Custom" else "Default",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (settings.hasCustomSavePath) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Surface(
                        color = colors.surfaceContainerHigh,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${storage.folderDisplayPath} / <Date> / {Audio, Video}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { folderPickerLauncher.launch(null) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Change Folder")
                        }
                        if (settings.hasCustomSavePath) {
                            OutlinedButton(
                                onClick = { viewModel.resetSaveLocationToDefault() },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Default")
                            }
                        }
                    }

                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))

                    val totalSafe = storage.totalBytes.coerceAtLeast(1L)
                    val usedFraction = ((totalSafe - storage.freeBytes).toFloat() / totalSafe).coerceIn(0f, 1f)
                    val freeGb = storage.freeBytes / 1_000_000_000.0

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${formatBytesCompact(storage.appRecordingsBytes)} recorded",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f GB free", freeGb),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (freeGb < settings.lowStorageAlertGb) semantics.warningAmber else colors.primary
                        )
                    }

                    LinearProgressIndicator(
                        progress = { usedFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (freeGb < settings.lowStorageAlertGb) semantics.warningAmber else colors.primary,
                        trackColor = colors.surfaceContainerHighest
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Low-Storage Alert", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceContainerHigh)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(1, 2, 5).forEach { gb ->
                                val active = settings.lowStorageAlertGb == gb
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (active) colors.primaryContainer else Color.Transparent)
                                        .tactileClick { viewModel.setLowStorageAlertGb(gb) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$gb GB",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))

                    Text("Auto-Split Interval", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceContainerHigh)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AutoSplitInterval.entries.forEach { interval ->
                            val active = settings.autoSplitInterval == interval
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (active) colors.primaryContainer else Color.Transparent)
                                    .tactileClick { viewModel.setAutoSplitInterval(interval) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = interval.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Floating Background Widget (28..72 dp with real App Icon preview)
        item(key = "floating") {
            SettingsGlassCard(title = "Floating Widget", icon = Icons.Rounded.BubbleChart) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CleanSwitchRow(
                        title = "Background Floating Widget",
                        checked = settings.floatingButtonEnabled && canDrawOverlay,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && !Settings.canDrawOverlays(context)) {
                                PermissionNavigationHelper.openOverlaySettings(context)
                                viewModel.setFloatingButtonEnabled(true)
                            } else {
                                viewModel.setFloatingButtonEnabled(wantEnable)
                            }
                        }
                    )

                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Widget Size (${settings.floatingButtonSizeDp} dp)",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface
                        )
                        FloatingWidgetIconPreviewSample(
                            sizeDp = settings.floatingButtonSizeDp,
                            animated = settings.floatingButtonAnimated
                        )
                    }

                    Slider(
                        value = settings.floatingButtonSizeDp.toFloat(),
                        onValueChange = { viewModel.setFloatingButtonSizeDp(it.roundToInt()) },
                        valueRange = SettingsRepository.MIN_WIDGET_SIZE_DP.toFloat()..SettingsRepository.MAX_WIDGET_SIZE_DP.toFloat(),
                        steps = 10
                    )

                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))

                    CleanSwitchRow(
                        title = "Snap to Edge & Pulse",
                        checked = settings.floatingButtonAnimated,
                        onCheckedChange = { viewModel.setFloatingButtonAnimated(it) }
                    )

                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))

                    CleanSwitchRow(
                        title = "Show Timer on Widget",
                        checked = settings.showFloatingTimer,
                        onCheckedChange = { viewModel.setShowFloatingTimer(it) }
                    )
                }
            }
        }

        // 5. Permissions Center
        item(key = "permissions") {
            SettingsGlassCard(title = "Permissions", icon = Icons.Rounded.Security) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenPermissionsSheet)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Permissions & Background Access",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = if (corePermsReady) semantics.verifiedGreenContainer else semantics.warningAmberContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (corePermsReady) "Ready" else "Setup",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (corePermsReady) semantics.verifiedGreen else semantics.warningAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
                    }
                }
            }
        }

        // 6. Condensed Single-Row About Entry (Tap -> Dedicated AboutScreen + Back)
        item(key = "about") {
            SettingsGlassCard(title = "App", icon = Icons.Rounded.Info) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenAboutScreen)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "About",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface
                        )
                        Text(
                            text = "${AppBranding.APP_SHORT_NAME} v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Open About", tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun FloatingWidgetIconPreviewSample(sizeDp: Int, animated: Boolean) {
    val context = LocalContext.current
    val semantics = AppTheme.semanticColors
    val appIconBitmap = remember(context) {
        runCatching {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round)?.toBitmap(144, 144)?.asImageBitmap()
        }.getOrNull()
    }
    val infinite = rememberInfiniteTransition(label = "previewSonar")
    val pulseProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "previewSonarProgress"
    )
    Box(
        modifier = Modifier.size(84.dp),
        contentAlignment = Alignment.Center
    ) {
        if (animated) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val iconR = (sizeDp.dp.toPx() / 2f).coerceAtMost(size.minDimension / 2f - 4f)
                val maxExpand = 7.dp.toPx()
                val baseStroke = 2.2.dp.toPx()
                for (offset in floatArrayOf(0f, 0.5f)) {
                    val p = (pulseProgress + offset) % 1f
                    val fade = (1f - p) * (1f - p)
                    drawCircle(
                        color = semantics.recordRed.copy(alpha = (fade * 0.85f).coerceIn(0f, 1f)),
                        radius = iconR + (p * maxExpand),
                        style = Stroke(width = (baseStroke * (1f - 0.5f * p)).coerceAtLeast(1.dp.toPx()))
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .border(1.5.dp, semantics.glassBorderTop, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (appIconBitmap != null) {
                Image(
                    bitmap = appIconBitmap,
                    contentDescription = "Widget icon preview",
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }
        }
    }
}

@Composable
private fun SettingsGlassCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors
    val borderBrush = Brush.verticalGradient(listOf(semantics.glassBorderTop, semantics.glassBorderBottom))

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(start = 4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
            Text(text = title, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, borderBrush, RoundedCornerShape(20.dp)),
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 1.dp,
            shadowElevation = 2.dp
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun CleanSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
