/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui.components

import java.util.Locale
import kotlin.math.roundToInt

fun formatBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1_048_576L -> "${(bytes / 1024.0).roundToInt().coerceAtLeast(1)} KB"
        bytes < 1_073_741_824L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        else -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
    }
}

fun formatDurationClock(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

object DeviceSpecFormatter {
    fun formatDeviceDisplayName(manufacturer: String, model: String): String {
        val cleanMfg = manufacturer.trim()
        val cleanModel = model.trim()
        val combined = when {
            cleanMfg.isEmpty() -> cleanModel
            cleanModel.isEmpty() -> cleanMfg
            cleanModel.lowercase(Locale.US).startsWith(cleanMfg.lowercase(Locale.US)) -> cleanModel
            else -> "$cleanMfg $cleanModel"
        }
        return combined
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ") { token ->
                if (token.any { it.isUpperCase() }) {
                    token
                } else {
                    token.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
                    }
                }
            }
    }

    fun formatChipsetAndAbi(socModel: String?, primaryAbi: String?): String {
        val soc = socModel?.trim()?.takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
        val abi = primaryAbi?.trim()?.takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
        return listOfNotNull(soc, abi).joinToString(" • ").ifEmpty { "Unknown" }
    }
}
