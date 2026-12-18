/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraFront
import androidx.compose.material.icons.rounded.CameraRear
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.evidencerecorder.app.config.CameraLensPreference
import com.evidencerecorder.app.ui.theme.AppTheme

/**
 * 120Hz layer-only tactile spring click effect (zero layout/recomposition churn on press).
 */
fun Modifier.tactileClick(
    enabled: Boolean = true,
    pressedScale: Float = 0.93f,
    hapticType: HapticFeedbackType? = HapticFeedbackType.TextHandleMove,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tactileScale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = {
                hapticType?.let { haptic.performHapticFeedback(it) }
                onClick()
            }
        )
}

/**
 * Custom dual Audio + Video capture glyph for the Record dock tab & BGAV brand headers:
 * combines an optical camera lens bezel, inner lens sheen arc, symmetric acoustic wave bars,
 * and an active record core so it represents BOTH Audio and Video (never a plain mic icon).
 */
@Composable
fun BgavDualCaptureGlyph(
    tint: Color,
    accentTint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val outerR = minOf(w, h) * 0.42f
        val strokeW = (minOf(w, h) * 0.095f).coerceAtLeast(1.8f)

        // Outer camera lens ring
        drawCircle(
            color = tint,
            radius = outerR,
            center = Offset(cx, cy),
            style = Stroke(width = strokeW)
        )

        // Subtle optical reflection arc
        val arcR = outerR * 0.66f
        drawArc(
            color = tint.copy(alpha = 0.75f),
            startAngle = 205f,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = Offset(cx - arcR, cy - arcR),
            size = Size(arcR * 2f, arcR * 2f),
            style = Stroke(width = strokeW * 0.75f, cap = StrokeCap.Round)
        )

        // Symmetric left/right acoustic audio wave bars inside the lens frame
        val waveXOffset = outerR * 0.56f
        val waveHalfH = outerR * 0.28f
        drawLine(
            color = tint,
            start = Offset(cx - waveXOffset, cy - waveHalfH),
            end = Offset(cx - waveXOffset, cy + waveHalfH),
            strokeWidth = strokeW * 0.85f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(cx + waveXOffset, cy - waveHalfH),
            end = Offset(cx + waveXOffset, cy + waveHalfH),
            strokeWidth = strokeW * 0.85f,
            cap = StrokeCap.Round
        )

        // Active central record core
        drawCircle(
            color = accentTint,
            radius = outerR * 0.34f,
            center = Offset(cx, cy)
        )
    }
}

/**
 * Distinct Rear (`CameraRear`) vs Front (`CameraFront`) camera toggle button with
 * smooth 3D Y-axis 180-degree spring flip animation.
 */
@Composable
fun CameraLensFlipButton(
    lens: CameraLensPreference,
    enabled: Boolean = true,
    onFlip: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isDark = AppTheme.isDark
    var flipStep by remember { mutableIntStateOf(0) }
    val rotationY by animateFloatAsState(
        targetValue = flipStep * 180f,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = 340f
        ),
        label = "camera3DFlip"
    )

    val normalizedAngle = ((rotationY % 360f) + 360f) % 360f
    val counterFlip = if (normalizedAngle in 90f..270f) 180f else 0f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.width(72.dp)
    ) {
        Surface(
            modifier = Modifier
                .size(54.dp)
                .semantics {
                    contentDescription = "Switch camera"
                    role = Role.Button
                }
                .graphicsLayer {
                    this.rotationY = rotationY
                    cameraDistance = 12f * density
                }
                .clip(CircleShape)
                .border(1.dp, colors.primary.copy(alpha = if (isDark) 0.22f else 0.30f), CircleShape)
                .tactileClick(enabled = enabled) {
                    flipStep++
                    onFlip()
                },
            color = colors.primaryContainer,
            shape = CircleShape,
            shadowElevation = if (isDark) 0.dp else 2.dp
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.graphicsLayer { this.rotationY = counterFlip }
            ) {
                AnimatedContent(
                    targetState = lens,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "lensIconSwap"
                ) { currentLens ->
                    Icon(
                        imageVector = if (currentLens == CameraLensPreference.FRONT) {
                            Icons.Rounded.CameraFront
                        } else {
                            Icons.Rounded.CameraRear
                        },
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(23.dp)
                    )
                }
            }
        }
        Text(
            text = lens.label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isDark) colors.onSurfaceVariant else colors.onSurface.copy(alpha = 0.82f),
            maxLines = 1
        )
    }
}
