/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evidencerecorder.app.BuildConfig
import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.config.AppThemeMode
import com.evidencerecorder.app.config.AudioProfile
import com.evidencerecorder.app.config.AutoSplitInterval
import com.evidencerecorder.app.config.VideoCodecPreference
import com.evidencerecorder.app.config.VideoQualityProfile
import com.evidencerecorder.app.ui.MainViewModel
import com.evidencerecorder.app.ui.components.BgavDualCaptureGlyph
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
    onOpenPermissionsSheet: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val storage by viewModel.storageSnapshot.collectAsStateWithLifecycle()
    val encoderReport by viewModel.encoderReport.collectAsStateWithLifecycle()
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
    var showLegalSheet by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineSmall,
            color = colors.onBackground
        )

        // 1. Appearance (Zero captions)
        SettingsSection(title = "Appearance", icon = Icons.Rounded.Palette) {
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
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                    CleanSwitchRow(
                        title = "Wallpaper Dynamic Color",
                        checked = settings.useDynamicColor,
                        onCheckedChange = { viewModel.setUseDynamicColor(it) }
                    )
                }
            }
        }

        // 2. Default Quality Preferences (Clean Dropdowns — Zero Captions)
        SettingsSection(title = "Quality Defaults", icon = Icons.Rounded.HighQuality) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Video Quality Dropdown
                ExposedDropdownMenuBox(
                    expanded = videoDropdownExpanded,
                    onExpandedChange = { videoDropdownExpanded = it }
                ) {
                    OutlinedTextField(
                        value = settings.videoProfile.dropdownLabel,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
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
                                        text = profile.dropdownLabel,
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

                // Audio Quality Dropdown
                ExposedDropdownMenuBox(
                    expanded = audioDropdownExpanded,
                    onExpandedChange = { audioDropdownExpanded = it }
                ) {
                    OutlinedTextField(
                        value = settings.audioProfile.dropdownLabel,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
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

                // Compact Video Codec Selector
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

                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

                CleanSwitchRow(
                    title = "Show Camera Preview",
                    checked = settings.showVideoPreview,
                    onCheckedChange = { viewModel.setLivePreviewVisibility(it) }
                )
            }
        }

        // 3. Storage & Save Path (Universal Default + Custom Save Folder Picker)
        SettingsSection(title = "Storage & Save Path", icon = Icons.Rounded.Storage) {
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

                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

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

                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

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

        // 4. Floating Background Widget (Zero Captions)
        SettingsSection(title = "Floating Widget", icon = Icons.Rounded.BubbleChart) {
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

                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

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
                    FloatingButtonPreviewSample(
                        sizeDp = settings.floatingButtonSizeDp,
                        animated = settings.floatingButtonAnimated
                    )
                }

                Slider(
                    value = settings.floatingButtonSizeDp.toFloat(),
                    onValueChange = { viewModel.setFloatingButtonSizeDp(it.roundToInt()) },
                    valueRange = 44f..76f,
                    steps = 7
                )

                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

                CleanSwitchRow(
                    title = "Pulse & Edge-Snap Animation",
                    checked = settings.floatingButtonAnimated,
                    onCheckedChange = { viewModel.setFloatingButtonAnimated(it) }
                )
            }
        }

        // 5. Permissions Center Shortcut
        SettingsSection(title = "Permissions", icon = Icons.Rounded.Security) {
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

        // 6. About & Realtime Updates (Embedded cleanly at the bottom of Settings!)
        SettingsSection(title = "About & Updates", icon = Icons.Rounded.Info) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(colors.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        BgavDualCaptureGlyph(
                            tint = colors.onPrimaryContainer,
                            accentTint = semantics.recordRed,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = AppBranding.APP_FULL_NAME,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Surface(
                            color = colors.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Text(
                    text = AppBranding.SHORT_DESCRIPTION,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )

                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

                // Realtime Hardware & Privacy Status
                val hwCodec = when {
                    encoderReport?.hasHardwareHevc == true -> "HEVC (${encoderReport?.hevcEncoderName})"
                    encoderReport?.hasHardwareAvc == true -> "H.264 (${encoderReport?.avcEncoderName})"
                    else -> "H.264 Hardware"
                }
                CompactInfoRow("Network", "Zero Internet • 100% Offline", semantics.verifiedGreen)
                CompactInfoRow("Edition", BuildConfig.DIST_CHANNEL)
                CompactInfoRow("Encoder", hwCodec)
                CompactInfoRow("Device", "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})")
                CompactInfoRow("Original Creator", "${AppBranding.DEVELOPER_NAME} (${AppBranding.DEVELOPER_HANDLE})")
                CompactInfoRow("License", "${AppBranding.LICENSE_NAME} (${AppBranding.LICENSE_SPDX})", colors.primary)

                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

                // Mandatory GPLv3 §5(d) & §7(b) Interactive Legal Notice & Creator Rights Trigger
                Surface(
                    color = colors.surfaceContainerHigh,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showLegalSheet = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(19.dp)
                            )
                            Column {
                                Text(
                                    text = "License, Creator Rights & Contribute",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.onSurface
                                )
                                Text(
                                    text = AppBranding.COPYRIGHT_NOTICE,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
                    }
                }

                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

                // Concise Realtime Changelog
                Text(
                    text = "Changelog",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )

                for (rel in AppBranding.CHANGELOG_RELEASES) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "v${rel.versionName} • ${rel.dateLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary
                        )
                        for (line in rel.highlights) {
                            Text(
                                text = "• $line",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }

                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

                // GitHub & Debug Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { openExternalBrowser(context, AppBranding.GITHUB_RELEASES_URL) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Updates")
                    }
                    FilledTonalButton(
                        onClick = { openExternalBrowser(context, AppBranding.GITHUB_ISSUES_URL) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Issues")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { openExternalBrowser(context, AppBranding.GITHUB_REPO_URL) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("GitHub")
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(13.dp))
                    }
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("BGAV Debug Info", viewModel.buildDeviceDebugInfoText()))
                            viewModel.postUiMessage("Debug info copied")
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy Specs")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showLegalSheet) {
        val legalSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showLegalSheet = false },
            sheetState = legalSheetState,
            containerColor = colors.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "License & Creator Rights",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface
                )

                Surface(
                    color = colors.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Original Creator & Copyright",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary
                        )
                        Text(
                            text = AppBranding.COPYRIGHT_NOTICE,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = "${AppBranding.APP_FULL_NAME} • ${AppBranding.LICENSE_NAME} (${AppBranding.LICENSE_SPDX})",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = colors.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Fork & Attribution Requirement (GPLv3 §5d & §7b)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary
                        )
                        Text(
                            text = AppBranding.SECTION_7B_ATTRIBUTION_RULE,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = colors.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Brand & Trademark Reservation (GPLv3 §7e)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary
                        )
                        Text(
                            text = AppBranding.TRADEMARK_NOTICE,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = colors.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Open-Source Libraries (100% Apache-2.0)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary
                        )
                        Text(
                            text = "• AndroidX Core, Lifecycle, Activity Compose & DataStore\n• Jetpack Compose & Material 3\n• AndroidX Media3 (Muxer, Container, ExoPlayer & UI)\n• Kotlin Standard Library & Coroutines",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { openExternalBrowser(context, AppBranding.GITHUB_LICENSE_URL) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("GPLv3 Text")
                    }
                    FilledTonalButton(
                        onClick = { openExternalBrowser(context, AppBranding.GITHUB_CONTRIBUTING_URL) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Contribute")
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactInfoRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FloatingButtonPreviewSample(sizeDp: Int, animated: Boolean) {
    val semantics = AppTheme.semanticColors
    val infinite = rememberInfiniteTransition(label = "previewPulse")
    val alpha by infinite.animateFloat(
        initialValue = 0.14f,
        targetValue = 0.36f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "previewAlpha"
    )
    Box(
        modifier = Modifier.size(76.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(if (animated) semantics.recordRed.copy(alpha = alpha) else Color.Transparent)
                .padding(4.dp)
                .clip(CircleShape)
                .background(Color(0xFF0B1120))
                .border(2.dp, semantics.recordRed, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size((sizeDp * 0.34f).dp)
                    .clip(CircleShape)
                    .background(semantics.recordRed)
            )
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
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
            modifier = Modifier.fillMaxWidth(),
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp)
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

private fun openExternalBrowser(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
