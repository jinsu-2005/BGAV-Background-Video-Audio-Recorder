/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.evidencerecorder.app.BuildConfig
import com.evidencerecorder.app.ui.components.BgavDualCaptureGlyph
import com.evidencerecorder.app.ui.theme.AppTheme

object PermissionNavigationHelper {

    fun hasRuntimePermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun findActivity(context: Context): Activity? {
        var cur: Context? = context
        while (cur is ContextWrapper) {
            if (cur is Activity) return cur
            cur = cur.baseContext
        }
        return null
    }

    /**
     * Detects when Android 11–17 has suppressed the runtime dialog ("Don't ask again" / two denials)
     * so we can route the user straight into System Settings instead of silently no-oping.
     */
    fun isRuntimeDialogSuppressed(
        context: Context,
        permission: String,
        requestedOnceBefore: Boolean
    ): Boolean {
        if (hasRuntimePermission(context, permission)) return false
        if (!requestedOnceBefore) return false
        val activity = findActivity(context) ?: return false
        return !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
    }

    fun isBatteryUnrestricted(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openAppDetailsSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openNotificationSettings(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            openAppDetailsSettings(context)
        }
    }

    fun openAllFilesAccessSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.onFailure {
                    openAppDetailsSettings(context)
                }
            }
        }
    }

    fun openIgnoreBatteryOptimizations(context: Context) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure {
                openAppDetailsSettings(context)
            }
        }
    }

    fun openOverlaySettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure {
            openAppDetailsSettings(context)
        }
    }
}

/**
 * Guided first-install & on-demand Permissions Center UI.
 * Clearly separates Core Recording permissions from Background & Storage enhancements,
 * automatically routing blocked permissions directly into Android System Settings.
 */
@Composable
fun PermissionsOnboardingSheetContent(
    context: Context,
    refreshKey: Int,
    hasAllFiles: Boolean,
    coreRequestedOnceBefore: Boolean,
    onRequestSingleOrBatchPerm: (Array<String>) -> Unit,
    onContinue: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors

    val micGranted = remember(refreshKey) {
        PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.RECORD_AUDIO)
    }
    val camGranted = remember(refreshKey) {
        PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.CAMERA)
    }
    val notifGranted = remember(refreshKey) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            PermissionNavigationHelper.hasRuntimePermission(context, Manifest.permission.POST_NOTIFICATIONS)
    }
    val batteryGranted = remember(refreshKey) {
        PermissionNavigationHelper.isBatteryUnrestricted(context)
    }
    val overlayGranted = remember(refreshKey) {
        Settings.canDrawOverlays(context)
    }

    val micBlocked = remember(refreshKey, coreRequestedOnceBefore) {
        PermissionNavigationHelper.isRuntimeDialogSuppressed(
            context,
            Manifest.permission.RECORD_AUDIO,
            coreRequestedOnceBefore
        )
    }
    val camBlocked = remember(refreshKey, coreRequestedOnceBefore) {
        PermissionNavigationHelper.isRuntimeDialogSuppressed(
            context,
            Manifest.permission.CAMERA,
            coreRequestedOnceBefore
        )
    }
    val notifBlocked = remember(refreshKey, coreRequestedOnceBefore) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            PermissionNavigationHelper.isRuntimeDialogSuppressed(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
                coreRequestedOnceBefore
            )
    }

    val showAllFilesRow = BuildConfig.ALLOW_ALL_FILES_ACCESS
    val totalCoreChecks = if (showAllFilesRow) 5 else 4
    val readyCount = buildList {
        add(micGranted)
        add(camGranted)
        add(notifGranted)
        if (showAllFilesRow) add(hasAllFiles)
        add(batteryGranted)
    }.count { it }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Banner
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                BgavDualCaptureGlyph(
                    tint = colors.onPrimaryContainer,
                    accentTint = semantics.recordRed,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "BGAV Permissions Setup",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface
                )
                Text(
                    text = "$readyCount of $totalCoreChecks core & background checks ready",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (micGranted && camGranted) semantics.verifiedGreen else colors.onSurfaceVariant
                )
            }
        }

        // One-tap batch grant banner if neither Mic nor Camera has been granted yet
        if (!micGranted || !camGranted || !notifGranted) {
            val allSuppressed = (!micGranted && micBlocked) && (!camGranted && camBlocked)
            Surface(
                color = colors.primaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.primary.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (allSuppressed) {
                                "Enable blocked permissions in App Settings"
                            } else {
                                "Allow Mic, Camera & Notifications in 1 tap"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (allSuppressed) {
                                PermissionNavigationHelper.openAppDetailsSettings(context)
                            } else {
                                val batch = buildList {
                                    if (!micGranted) add(Manifest.permission.RECORD_AUDIO)
                                    if (!camGranted) add(Manifest.permission.CAMERA)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifGranted) {
                                        add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                                if (batch.isNotEmpty()) {
                                    onRequestSingleOrBatchPerm(batch.toTypedArray())
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (allSuppressed) "Settings" else "Allow All")
                    }
                }
            }
        }

        // Core Capture Permissions Card
        Surface(
            color = colors.surfaceContainer,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                PermissionCheckRow(
                    icon = Icons.Rounded.Mic,
                    title = "Microphone",
                    badge = "Required",
                    granted = micGranted,
                    opensSettings = micBlocked,
                    actionLabel = if (micBlocked) "Settings" else "Allow",
                    onAction = {
                        if (micBlocked) {
                            PermissionNavigationHelper.openAppDetailsSettings(context)
                        } else {
                            onRequestSingleOrBatchPerm(arrayOf(Manifest.permission.RECORD_AUDIO))
                        }
                    }
                )
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                PermissionCheckRow(
                    icon = Icons.Rounded.Videocam,
                    title = "Camera",
                    badge = "Video",
                    granted = camGranted,
                    opensSettings = camBlocked,
                    actionLabel = if (camBlocked) "Settings" else "Allow",
                    onAction = {
                        if (camBlocked) {
                            PermissionNavigationHelper.openAppDetailsSettings(context)
                        } else {
                            onRequestSingleOrBatchPerm(arrayOf(Manifest.permission.CAMERA))
                        }
                    }
                )
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                PermissionCheckRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Recording Controls Notification",
                    badge = "Status Bar",
                    granted = notifGranted,
                    opensSettings = notifBlocked,
                    actionLabel = if (notifBlocked) "Settings" else "Allow",
                    onAction = {
                        if (notifBlocked || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            PermissionNavigationHelper.openNotificationSettings(context)
                        } else {
                            onRequestSingleOrBatchPerm(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                        }
                    }
                )
            }
        }

        // Storage & Screen-Off Background Reliability Card
        Surface(
            color = colors.surfaceContainer,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                if (showAllFilesRow) {
                    PermissionCheckRow(
                        icon = Icons.Rounded.Folder,
                        title = "Direct BGAV Recorder Folder",
                        badge = "Storage",
                        granted = hasAllFiles,
                        opensSettings = true,
                        actionLabel = "Enable",
                        onAction = { PermissionNavigationHelper.openAllFilesAccessSettings(context) }
                    )
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                }
                PermissionCheckRow(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "Unrestricted Screen-Off Battery",
                    badge = "Background",
                    granted = batteryGranted,
                    opensSettings = true,
                    actionLabel = "Enable",
                    onAction = { PermissionNavigationHelper.openIgnoreBatteryOptimizations(context) }
                )
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                PermissionCheckRow(
                    icon = Icons.Rounded.BubbleChart,
                    title = "Floating Background Widget",
                    badge = "Optional",
                    granted = overlayGranted,
                    opensSettings = true,
                    actionLabel = "Enable",
                    onAction = { PermissionNavigationHelper.openOverlaySettings(context) }
                )
            }
        }

        // Bottom Actions: Open System App Settings + Continue
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { PermissionNavigationHelper.openAppDetailsSettings(context) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("App Settings")
            }
            Button(
                onClick = onContinue,
                modifier = Modifier.weight(1.2f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(if (micGranted && camGranted) "Done" else "Continue")
            }
        }
    }
}

@Composable
private fun PermissionCheckRow(
    icon: ImageVector,
    title: String,
    badge: String,
    granted: Boolean,
    opensSettings: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = AppTheme.semanticColors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (granted) semantics.verifiedGreenContainer else colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) semantics.verifiedGreen else colors.primary,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface
            )
            Text(
                text = if (granted) "Enabled" else badge,
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) semantics.verifiedGreen else colors.onSurfaceVariant
            )
        }
        if (granted) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Granted",
                tint = semantics.verifiedGreen,
                modifier = Modifier.size(22.dp)
            )
        } else {
            FilledTonalButton(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelMedium)
                if (opensSettings) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}
