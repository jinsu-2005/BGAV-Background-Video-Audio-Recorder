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

    val readyCount = listOf(micGranted, camGranted, notifGranted, hasAllFiles, batteryGranted).count { it }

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
                    text = "$readyCount of 5 core & background checks ready",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (micGranted && camGranted) semantics.verifiedGreen else colors.onSurfaceVariant
