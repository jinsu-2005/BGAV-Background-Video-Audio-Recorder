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
    val onWarningAmberContainer: Color,
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val glassBorderTop: Color,
    val glassBorderBottom: Color,
    val heartPink: Color
)

private val DarkSemanticColors = SemanticColors(
    recordRed = Color(0xFFFF4D5A),
    recordRedContainer = Color(0xFF3E151B),
    onRecordRedContainer = Color(0xFFFFCFD3),
    verifiedGreen = Color(0xFF2DD47C),
    verifiedGreenContainer = Color(0xFF0E2F1E),
    onVerifiedGreenContainer = Color(0xFFA7F3D0),
    warningAmber = Color(0xFFFBBF24),
    warningAmberContainer = Color(0xFF38270B),
    onWarningAmberContainer = Color(0xFFFDE68A),
    glassSurface = Color(0xCC141B29),
    glassSurfaceElevated = Color(0xDB1A2233),
    glassBorderTop = Color(0x3DFFFFFF),
    glassBorderBottom = Color(0x12FFFFFF),
    heartPink = Color(0xFFFB7185)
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
    onWarningAmberContainer = Color(0xFF78350F),
    glassSurface = Color(0xD9FFFFFF),
    glassSurfaceElevated = Color(0xE8F8FAFF),
    glassBorderTop = Color(0xCCFFFFFF),
    glassBorderBottom = Color(0x2E0F172A),
    heartPink = Color(0xFFE11D48)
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
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF00296B),
    primaryContainer = Color(0xFF163566),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF7DD3FC),
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF1A2940),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF003731),
    background = Color(0xFF080B12),
    onBackground = Color(0xFFF1F5FA),
    surface = Color(0xFF0C1019),
    onSurface = Color(0xFFF1F5FA),
    surfaceVariant = Color(0xFF171E2C),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF05070C),
    surfaceContainerLow = Color(0xFF111724),
    surfaceContainer = Color(0xFF161D2D),
    surfaceContainerHigh = Color(0xFF1E273B),
    surfaceContainerHighest = Color(0xFF27334B),
    outline = Color(0xFF3A4760),
    outlineVariant = Color(0xFF232C40),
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
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color.White,
    background = Color(0xFFF4F7FC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF4F7FC),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE6ECF5),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEEF3FA),
    surfaceContainerHigh = Color(0xFFE2EAF5),
    surfaceContainerHighest = Color(0xFFD6E0EE),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFFD1DAE8),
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
