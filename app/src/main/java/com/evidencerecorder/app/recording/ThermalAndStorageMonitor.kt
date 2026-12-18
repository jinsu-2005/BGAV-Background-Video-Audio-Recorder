/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.recording

import android.content.Context
import android.os.PowerManager
import android.os.StatFs
import java.io.File

data class StorageAlertStatus(
    val freeDeviceBytes: Long,
    val totalDeviceBytes: Long,
    val isLowSpaceWarning: Boolean,
    val mustStopSafely: Boolean,
    val warningMessage: String?
)

class ThermalAndStorageMonitor(
    private val context: Context,
    private val onThermalStatusChanged: (status: Int, label: String) -> Unit
) {
    companion object {
        const val SAFE_RESERVE_BYTES = 300_000_000L // 300 MB reserve so last file finalizes cleanly

        fun evaluateFreeStorageBytes(
            freeBytes: Long,
            totalBytes: Long,
            alertThresholdGb: Int
        ): StorageAlertStatus {
            val safeFree = freeBytes.coerceAtLeast(0L)
            val warnThresholdBytes = alertThresholdGb.toLong().coerceAtLeast(1L) * 1_000_000_000L
            val mustStop = safeFree <= SAFE_RESERVE_BYTES
            val isWarn = mustStop || safeFree <= warnThresholdBytes

            val msg = when {
                mustStop -> "Storage full (${safeFree / 1_000_000L} MB left). Saved & stopped safely."
                safeFree <= 1_000_000_000L -> "Low storage: ${safeFree / 1_000_000L} MB remaining."
                isWarn -> "Low storage: ${String.format(java.util.Locale.US, "%.1f", safeFree / 1_000_000_000.0)} GB remaining."
                else -> null
            }

            return StorageAlertStatus(
                freeDeviceBytes = safeFree,
                totalDeviceBytes = totalBytes.coerceAtLeast(0L),
                isLowSpaceWarning = isWarn,
                mustStopSafely = mustStop,
                warningMessage = msg
            )
        }

        fun thermalStatusName(status: Int): String = when (status) {
            PowerManager.THERMAL_STATUS_NONE -> "Normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "Warm"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "Hot"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
            else -> "Normal"
        }
    }

    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private var thermalListener: PowerManager.OnThermalStatusChangedListener? = null

    fun startThermalMonitoring() {
        if (thermalListener != null) return
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            onThermalStatusChanged(status, thermalStatusName(status))
        }
        thermalListener = listener
        try {
            powerManager.addThermalStatusListener(listener)
            val current = powerManager.currentThermalStatus
            onThermalStatusChanged(current, thermalStatusName(current))
        } catch (_: Exception) {
            onThermalStatusChanged(PowerManager.THERMAL_STATUS_NONE, "Normal")
        }
    }

    fun stopThermalMonitoring() {
        val listener = thermalListener ?: return
        thermalListener = null
        try {
            powerManager.removeThermalStatusListener(listener)
        } catch (_: Exception) {
        }
    }

    fun evaluateFreeStorage(targetDir: File, alertThresholdGb: Int): StorageAlertStatus {
        targetDir.mkdirs()
        val stat = StatFs(targetDir.absolutePath)
        return evaluateFreeStorageBytes(
            freeBytes = stat.availableBytes,
            totalBytes = stat.totalBytes,
            alertThresholdGb = alertThresholdGb
        )
    }
}
