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
