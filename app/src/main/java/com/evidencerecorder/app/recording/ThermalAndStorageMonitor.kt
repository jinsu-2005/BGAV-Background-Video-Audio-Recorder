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
        private const val SAFE_RESERVE_BYTES = 300_000_000L // 300 MB reserve so last file finalizes cleanly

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
