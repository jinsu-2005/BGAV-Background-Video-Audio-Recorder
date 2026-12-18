/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.evidencerecorder.app.config.AppThemeMode

@Immutable
data class SemanticColors(
    val recordRed: Color,
    val recordRedContainer: Color,
    val onRecordRedContainer: Color,
    val verifiedGreen: Color,
    val verifiedGreenContainer: Color,
    val onVerifiedGreenContainer: Color,
    val warningAmber: Color,
    val warningAmberContainer: Color,
    val onWarningAmberContainer: Color
)

private val DarkSemanticColors = SemanticColors(
    recordRed = Color(0xFFFF4D4F),
    recordRedContainer = Color(0xFF3E161B),
    onRecordRedContainer = Color(0xFFFFC9CC),
    verifiedGreen = Color(0xFF2DD47C),
    verifiedGreenContainer = Color(0xFF0E2F1E),
    onVerifiedGreenContainer = Color(0xFFA7F3D0),
    warningAmber = Color(0xFFFBBF24),
    warningAmberContainer = Color(0xFF38270B),
    onWarningAmberContainer = Color(0xFFFDE68A)
)

private val LightSemanticColors = SemanticColors(
    recordRed = Color(0xFFDC2626),
    recordRedContainer = Color(0xFFFEE2E2),
    onRecordRedContainer = Color(0xFF7F1D1D),
    verifiedGreen = Color(0xFF15803D),
    verifiedGreenContainer = Color(0xFFDCFCE7),
    onVerifiedGreenContainer = Color(0xFF14532D),
    warningAmber = Color(0xFFB45309),
    warningAmberContainer = Color(0xFFFEF3C7),
    onWarningAmberContainer = Color(0xFF78350F)
)

val LocalSemanticColors = staticCompositionLocalOf { DarkSemanticColors }
val LocalIsDarkTheme = staticCompositionLocalOf { true }

object AppTheme {
    val semanticColors: SemanticColors
        @Composable
        get() = LocalSemanticColors.current

    val isDark: Boolean
        @Composable
        get() = LocalIsDarkTheme.current
}

private val FallbackDarkColorScheme = darkColorScheme(
    primary = Color(0xFF6BA4FF),
    onPrimary = Color(0xFF00296B),
    primaryContainer = Color(0xFF1A3A6E),
    onPrimaryContainer = Color(0xFFD8E6FF),
    secondary = Color(0xFF8AB4F8),
    onSecondary = Color(0xFF07254E),
    secondaryContainer = Color(0xFF1F2A3C),
    onSecondaryContainer = Color(0xFFE2ECF9),
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF003731),
    background = Color(0xFF0C0F14),
    onBackground = Color(0xFFF1F5FA),
    surface = Color(0xFF10141C),
    onSurface = Color(0xFFF1F5FA),
    surfaceVariant = Color(0xFF1C222E),
    onSurfaceVariant = Color(0xFF9AA5B8),
    surfaceContainerLowest = Color(0xFF080A0E),
    surfaceContainerLow = Color(0xFF151A23),
    surfaceContainer = Color(0xFF1A202B),
    surfaceContainerHigh = Color(0xFF222937),
    surfaceContainerHighest = Color(0xFF2B3445),
    outline = Color(0xFF394457),
    outlineVariant = Color(0xFF252D3D),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF4A0A0D),
    errorContainer = Color(0xFF3E161B),
    onErrorContainer = Color(0xFFFFD6D9)
)

private val FallbackLightColorScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF0F2B6B),
    secondary = Color(0xFF3B5A8C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6EEF9),
    onSecondaryContainer = Color(0xFF162C4F),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color.White,
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFF6F8FC),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE8EDF5),
    onSurfaceVariant = Color(0xFF526074),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEEF2F8),
    surfaceContainerHigh = Color(0xFFE4EAF3),
    surfaceContainerHighest = Color(0xFFD9E1EE),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFFD5DCE8),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun EvidenceRecorderTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    useDynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    val context = LocalContext.current
    val colorScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> FallbackDarkColorScheme
        else -> FallbackLightColorScheme
    }

    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(
        LocalSemanticColors provides semanticColors,
        LocalIsDarkTheme provides darkTheme
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
