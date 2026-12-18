/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.recording

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.evidencerecorder.app.R
import com.evidencerecorder.app.config.RecorderSettings
import com.evidencerecorder.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure orientation-aware semicircle geometry for the background floating radial menu.
 * Screen coordinate convention: 0 deg = right, -90 deg = up, 180 deg = left, +90 deg = down.
 */
object FloatingRadialLayoutMath {

    enum class RadialAnchorZone {
        LEFT_EDGE,
        RIGHT_EDGE,
        CENTER_ABOVE,
        CENTER_BELOW
    }

    fun resolveZone(
        centerX: Float,
        centerY: Float,
        screenWidth: Int,
        topClearancePx: Float
    ): RadialAnchorZone {
        val safeW = screenWidth.coerceAtLeast(1).toFloat()
        return when {
            centerX < safeW * 0.28f -> RadialAnchorZone.LEFT_EDGE
            centerX > safeW * 0.72f -> RadialAnchorZone.RIGHT_EDGE
            centerY < topClearancePx -> RadialAnchorZone.CENTER_BELOW
            else -> RadialAnchorZone.CENTER_ABOVE
        }
    }

    fun computeButtonAnglesDeg(zone: RadialAnchorZone, count: Int): List<Float> {
        if (count <= 0) return emptyList()
        if (count == 1) {
            return listOf(
                when (zone) {
                    RadialAnchorZone.LEFT_EDGE -> 0f
                    RadialAnchorZone.RIGHT_EDGE -> 180f
                    RadialAnchorZone.CENTER_ABOVE -> -90f
                    RadialAnchorZone.CENTER_BELOW -> 90f
                }
            )
        }
        val (startDeg, endDeg) = when (zone) {
            RadialAnchorZone.LEFT_EDGE -> if (count <= 3) -64f to 64f else -72f to 72f
            RadialAnchorZone.RIGHT_EDGE -> if (count <= 3) -116f to -244f else -108f to -252f
            RadialAnchorZone.CENTER_ABOVE -> if (count <= 3) -152f to -28f else -160f to -20f
            RadialAnchorZone.CENTER_BELOW -> if (count <= 3) 152f to 28f else 160f to 20f
        }
        val step = (endDeg - startDeg) / (count - 1).toFloat()
        return List(count) { idx -> startDeg + step * idx }
    }

    fun computeButtonOffsets(
        zone: RadialAnchorZone,
        count: Int,
        radiusPx: Float
    ): List<Pair<Float, Float>> {
        return computeButtonAnglesDeg(zone, count).map { deg ->
            val rad = deg * (PI / 180.0)
            val dx = (cos(rad) * radiusPx).toFloat()
            val dy = (sin(rad) * radiusPx).toFloat()
            dx to dy
        }
    }
}

/**
 * Ultra-lightweight native Canvas background floating quick-control widget.
 * Features:
 *  • Compact BGAV app icon bubble (default 32 dp, range 28..72 dp) with dual concentric sonar-ripple pulse
 *  • Optional toggleable live timer chip (`● 02:50 AUD`) that auto-flips left/right cleanly
 *  • Orientation-aware Semicircle Radial Menu (`Stop`, `Video`/`Audio`, `Flip`, `Open`, `Hide`)
 *    opening right on left edge, left on right edge, and above/below in floating center
 *  • Android 14-17 BAL-safe launch for Video/Open and instant in-process Stop
 */
class FloatingOverlayController(
    private val context: Context,
    private val settingsFlow: Flow<RecorderSettings>
) {
    private data class RadialActionSpec(
        @DrawableRes val iconResId: Int,
        val label: String,
        val accentColor: Int,
        val onClick: () -> Unit
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var latestSettings: RecorderSettings = RecorderSettings()
    private var latestLiveState: LiveRecordingState = LiveRecordingState()
    private var appInBackground: Boolean = false
    private var dismissedForCurrentBackgroundVisit: Boolean = false
    private var menuExpanded: Boolean = false

    private var lastBuiltRecordingState: Boolean? = null
    private var lastBuiltCaptureMode: CaptureMode? = null
    private var timerPlacedOnLeft: Boolean = false

    private var rootContainer: LinearLayout? = null
    private var bubbleView: FloatingBubbleCanvasView? = null
    private var liveTimerChip: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var radialMenuOverlay: FrameLayout? = null
    private var radialMenuParams: WindowManager.LayoutParams? = null

    private val autoCollapseRunnable = Runnable {
        if (menuExpanded) {
            collapseMenu()
        }
    }

    private val idleDimRunnable = Runnable {
        if (!menuExpanded) {
            rootContainer?.animate()?.alpha(0.68f)?.setDuration(260L)?.start()
        }
    }

    private val timerTickRunnable = object : Runnable {
        override fun run() {
            if (rootContainer == null || !latestLiveState.isRecording || !latestSettings.showFloatingTimer) {
                liveTimerChip?.visibility = View.GONE
                return
            }
            val startElapsed = latestLiveState.sessionStartedElapsedMs
            val sec = if (startElapsed > 0L) {
                ((SystemClock.elapsedRealtime() - startElapsed) / 1000L).coerceAtLeast(0L)
            } else 0L
            val modeTag = if (latestLiveState.captureMode.usesCamera) "VID" else "AUD"
            liveTimerChip?.apply {
                text = "● ${formatCompactClock(sec)} $modeTag"
                visibility = if (menuExpanded) View.GONE else View.VISIBLE
            }
            clampRootWithinScreen()
            mainHandler.postDelayed(this, 1_000L)
        }
    }

    init {
        scope.launch {
            settingsFlow.collect { s ->
                val prevShowTimer = latestSettings.showFloatingTimer
                latestSettings = s
                syncVisibilityAndAppearance()
                if (prevShowTimer != s.showFloatingTimer) {
                    if (s.showFloatingTimer && latestLiveState.isRecording && rootContainer != null) {
                        startOverlayTimerLoop()
                    } else if (!s.showFloatingTimer) {
                        stopOverlayTimerLoop()
                    }
                }
            }
        }
        scope.launch {
            EvidenceRecordingService.liveState.collect { st ->
                val wasRecording = latestLiveState.isRecording
                val prevMode = latestLiveState.captureMode
                latestLiveState = st

                bubbleView?.setRecordingState(
                    recording = st.isRecording,
                    isVideo = st.captureMode.usesCamera,
                    animated = latestSettings.floatingButtonAnimated
                )

                // CRITICAL FIX: only rebuild radial buttons when recording state or mode ACTUALLY changes,
                // never on 70ms audio RMS / byte updates (which previously destroyed buttons mid-tap!).
                if (menuExpanded &&
                    (st.isRecording != lastBuiltRecordingState || st.captureMode != lastBuiltCaptureMode)
                ) {
                    showRadialMenuOverlay()
                }

                if (st.isRecording && (!wasRecording || prevMode != st.captureMode)) {
                    if (latestSettings.showFloatingTimer) {
                        startOverlayTimerLoop()
                    }
                } else if (!st.isRecording) {
                    stopOverlayTimerLoop()
                }
            }
        }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        mainHandler.post {
            appInBackground = !inForeground
            if (inForeground) {
                dismissedForCurrentBackgroundVisit = false
                collapseMenu()
            }
            syncVisibilityAndAppearance()
        }
    }

    private fun syncVisibilityAndAppearance() {
        val shouldShow = appInBackground &&
            !dismissedForCurrentBackgroundVisit &&
            latestSettings.floatingButtonEnabled &&
            Settings.canDrawOverlays(context)

        if (!shouldShow) {
            removeOverlay()
            return
        }

        if (rootContainer == null) {
            attachOverlay()
        } else {
            val bubbleTotalPx = computeBubbleTotalPx(latestSettings.floatingButtonSizeDp)
            bubbleView?.let { bv ->
                val lp = bv.layoutParams
                if (lp.width != bubbleTotalPx || lp.height != bubbleTotalPx) {
                    lp.width = bubbleTotalPx
                    lp.height = bubbleTotalPx
                    bv.layoutParams = lp
                }
                bv.setIconDiameterPx(dpToPx(latestSettings.floatingButtonSizeDp))
                bv.setRecordingState(
                    recording = latestLiveState.isRecording,
                    isVideo = latestLiveState.captureMode.usesCamera,
                    animated = latestSettings.floatingButtonAnimated
                )
            }
            updateTimerChipVisibility()
            clampRootWithinScreen()
        }
    }

    private fun computeBubbleTotalPx(iconSizeDp: Int): Int =
        dpToPx(iconSizeDp) + dpToPx(16)

    private fun attachOverlay() {
        val iconPx = dpToPx(latestSettings.floatingButtonSizeDp)
        val totalPx = computeBubbleTotalPx(latestSettings.floatingButtonSizeDp)

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            alpha = 1f
        }

        val bubble = FloatingBubbleCanvasView(context).apply {
            layoutParams = LinearLayout.LayoutParams(totalPx, totalPx)
            setIconDiameterPx(iconPx)
            setRecordingState(
                recording = latestLiveState.isRecording,
                isVideo = latestLiveState.captureMode.usesCamera,
                animated = latestSettings.floatingButtonAnimated
            )
        }

        val timerBadge = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dpToPx(9), dpToPx(4), dpToPx(9), dpToPx(4))
            visibility = View.GONE
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(14).toFloat()
                setColor(Color.parseColor("#E61E293B"))
                setStroke(dpToPx(1), Color.parseColor("#88EF4444"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dpToPx(4)
                marginEnd = dpToPx(4)
            }
            setOnClickListener {
                wakeOpacity()
                toggleMenu()
            }
        }

        timerPlacedOnLeft = false
        container.addView(bubble)
        container.addView(timerBadge)

        val metrics = context.resources.displayMetrics
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dpToPx(6)
            y = (metrics.heightPixels * 0.38f).toInt()
        }

        attachDragAndTapListener(bubble, params)

        rootContainer = container
        bubbleView = bubble
        liveTimerChip = timerBadge
        layoutParams = params

        try {
            windowManager.addView(container, params)
            if (latestLiveState.isRecording && latestSettings.showFloatingTimer) {
                startOverlayTimerLoop()
            }
            scheduleIdleDim()
        } catch (_: Exception) {
            rootContainer = null
            bubbleView = null
            liveTimerChip = null
            layoutParams = null
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragAndTapListener(bubble: View, params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        val slop = dpToPx(8)

        bubble.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    wakeOpacity()
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > slop || abs(dy) > slop) {
                        if (!moved && menuExpanded) {
                            collapseMenu()
                        }
                        moved = true
                    }
                    if (moved) {
                        val metrics = context.resources.displayMetrics
                        val rootW = (rootContainer?.width ?: v.width).coerceAtLeast(v.width)
                        val rootH = (rootContainer?.height ?: v.height).coerceAtLeast(v.height)
                        params.x = (initialX + dx).coerceIn(0, (metrics.widthPixels - rootW).coerceAtLeast(0))
                        params.y = (initialY + dy).coerceIn(
                            dpToPx(36),
                            (metrics.heightPixels - rootH - dpToPx(48)).coerceAtLeast(dpToPx(36))
                        )
                        updateRootLayoutSafe()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        toggleMenu()
                    } else {
                        if (latestSettings.floatingButtonAnimated) {
                            snapToNearestEdge(params)
                        } else {
                            syncTimerSideOrder()
                            clampRootWithinScreen()
                        }
                        scheduleIdleDim()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun toggleMenu() {
        if (menuExpanded) {
            collapseMenu()
        } else {
            menuExpanded = true
            wakeOpacity()
            updateTimerChipVisibility()
            showRadialMenuOverlay()
            mainHandler.removeCallbacks(autoCollapseRunnable)
            mainHandler.postDelayed(autoCollapseRunnable, 5_500L)
        }
    }

    private fun showRadialMenuOverlay() {
        detachRadialMenuOverlay()
        val bubble = bubbleView ?: return
        val metrics = context.resources.displayMetrics
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels

        val bubbleLoc = IntArray(2)
        bubble.getLocationOnScreen(bubbleLoc)
        val bubbleW = bubble.width.takeIf { it > 0 } ?: computeBubbleTotalPx(latestSettings.floatingButtonSizeDp)
        val bubbleH = bubble.height.takeIf { it > 0 } ?: bubbleW
        val bubbleCenterX = if (bubbleLoc[0] == 0 && bubbleLoc[1] == 0) {
            (layoutParams?.x ?: 0) + bubbleW / 2f
        } else {
            bubbleLoc[0] + bubbleW / 2f
        }
        val bubbleCenterY = if (bubbleLoc[0] == 0 && bubbleLoc[1] == 0) {
            (layoutParams?.y ?: 0) + bubbleH / 2f
        } else {
            bubbleLoc[1] + bubbleH / 2f
        }

        val actions = buildRadialActions()
        lastBuiltRecordingState = latestLiveState.isRecording
        lastBuiltCaptureMode = latestLiveState.captureMode

        val zone = FloatingRadialLayoutMath.resolveZone(
            centerX = bubbleCenterX,
            centerY = bubbleCenterY,
            screenWidth = screenW,
            topClearancePx = dpToPx(150).toFloat()
        )
        val iconRadiusPx = dpToPx(latestSettings.floatingButtonSizeDp) / 2f
        val btnSizePx = dpToPx(56)
        val orbitRadiusPx = iconRadiusPx + dpToPx(64).toFloat()
        val offsets = FloatingRadialLayoutMath.computeButtonOffsets(zone, actions.size, orbitRadiusPx)

        val overlaySize = ((orbitRadiusPx + btnSizePx / 2f + dpToPx(16)) * 2f).toInt()
            .coerceAtMost(minOf(screenW, screenH))
        val overlayX = (bubbleCenterX - overlaySize / 2f).toInt()
            .coerceIn(0, (screenW - overlaySize).coerceAtLeast(0))
        val overlayY = (bubbleCenterY - overlaySize / 2f).toInt()
            .coerceIn(dpToPx(24), (screenH - overlaySize - dpToPx(24)).coerceAtLeast(dpToPx(24)))

        val localCx = bubbleCenterX - overlayX
        val localCy = bubbleCenterY - overlayY

        val radialArcOverlay = SemicircleBackdropFrameLayout(
            context = context,
            anchorX = localCx,
            anchorY = localCy,
            orbitRadius = orbitRadiusPx,
            zone = zone
        ).apply {
            setOnTouchListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE ||
                    ev.actionMasked == MotionEvent.ACTION_DOWN
                ) {
                    collapseMenu()
                    true
                } else {
                    false
                }
            }
        }

        val pad = dpToPx(6)
        actions.forEachIndexed { idx, spec ->
            val (dx, dy) = offsets[idx]
            val btn = createRadialCircleButton(spec, btnSizePx)
            val targetLeft = (localCx + dx - btnSizePx / 2f).toInt()
                .coerceIn(pad, (overlaySize - btnSizePx - pad).coerceAtLeast(pad))
            val targetTop = (localCy + dy - btnSizePx / 2f).toInt()
                .coerceIn(pad, (overlaySize - btnSizePx - pad).coerceAtLeast(pad))

            val flp = FrameLayout.LayoutParams(btnSizePx, btnSizePx).apply {
                gravity = Gravity.TOP or Gravity.START
                leftMargin = targetLeft
                topMargin = targetTop
            }

            // Smooth spring-out animation from bubble center along the semicircle arc
            btn.alpha = 0f
            btn.scaleX = 0.35f
            btn.scaleY = 0.35f
            btn.translationX = (localCx - (targetLeft + btnSizePx / 2f)) * 0.65f
            btn.translationY = (localCy - (targetTop + btnSizePx / 2f)) * 0.65f

            radialArcOverlay.addView(btn, flp)

            btn.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationX(0f)
                .translationY(0f)
                .setStartDelay((idx * 22L))
                .setDuration(190L)
                .setInterpolator(OvershootInterpolator(1.08f))
                .start()
        }

        val overlayParams = WindowManager.LayoutParams(
            overlaySize,
            overlaySize,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = overlayX
            y = overlayY
        }

        try {
            windowManager.addView(radialArcOverlay, overlayParams)
            radialMenuOverlay = radialArcOverlay
            radialMenuParams = overlayParams
        } catch (_: Exception) {
            radialMenuOverlay = null
            radialMenuParams = null
        }
    }

    private fun buildRadialActions(): List<RadialActionSpec> {
        return if (latestLiveState.isRecording) {
            buildList {
                add(
                    RadialActionSpec(
                        iconResId = R.drawable.ic_radial_stop,
                        label = "Stop",
                        accentColor = Color.parseColor("#FF4555")
                    ) {
                        EvidenceRecordingService.stopRecording(context)
                        collapseMenu()
                    }
                )
                if (latestLiveState.captureMode.usesCamera) {
                    add(
                        RadialActionSpec(
                            iconResId = R.drawable.ic_radial_flip,
                            label = "Flip",
                            accentColor = Color.parseColor("#818CF8")
                        ) {
                            EvidenceRecordingService.toggleCameraLens(context)
                            collapseMenu()
                        }
                    )
                    add(
                        RadialActionSpec(
                            iconResId = R.drawable.ic_radial_audio,
                            label = "Audio",
                            accentColor = Color.parseColor("#2DD4BF")
                        ) {
                            EvidenceRecordingService.switchCaptureMode(context, CaptureMode.AUDIO)
                            collapseMenu()
                        }
                    )
                } else {
                    add(
                        RadialActionSpec(
                            iconResId = R.drawable.ic_radial_video,
                            label = "Video",
                            accentColor = Color.parseColor("#38BDF8")
                        ) {
                            // Fire BAL-safe activity launch BEFORE removing overlay window!
                            openMainApp(startVideo = true)
                            collapseMenu()
                        }
                    )
                }
                add(
                    RadialActionSpec(
                        iconResId = R.drawable.ic_radial_open,
                        label = "Open",
                        accentColor = Color.parseColor("#CBD5E1")
                    ) {
                        openMainApp(startVideo = false)
                        collapseMenu()
                    }
                )
            }
        } else {
            listOf(
                RadialActionSpec(
                    iconResId = R.drawable.ic_radial_audio,
                    label = "Audio",
                    accentColor = Color.parseColor("#2DD4BF")
                ) {
                    EvidenceRecordingService.startRecording(
                        context,
                        CaptureMode.AUDIO,
                        latestSettings.cameraLens
                    )
                    collapseMenu()
                },
                RadialActionSpec(
                    iconResId = R.drawable.ic_radial_video,
                    label = "Video",
                    accentColor = Color.parseColor("#38BDF8")
                ) {
                    openMainApp(startVideo = true)
                    collapseMenu()
                },
                RadialActionSpec(
                    iconResId = R.drawable.ic_radial_open,
                    label = "Open",
                    accentColor = Color.parseColor("#CBD5E1")
                ) {
                    openMainApp(startVideo = false)
                    collapseMenu()
                },
                RadialActionSpec(
                    iconResId = R.drawable.ic_radial_hide,
                    label = "Hide",
                    accentColor = Color.parseColor("#94A3B8")
                ) {
                    dismissedForCurrentBackgroundVisit = true
                    removeOverlay()
                }
            )
        }
    }

    private fun createRadialCircleButton(spec: RadialActionSpec, sizePx: Int): LinearLayout {
        val iconPx = dpToPx(22)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            elevation = dpToPx(6).toFloat()
            setPadding(dpToPx(4), dpToPx(5), dpToPx(4), dpToPx(5))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#F40A0F1A"))
                setStroke(dpToPx(2), spec.accentColor)
            }

            val iconView = ImageView(context).apply {
                setImageResource(spec.iconResId)
                setColorFilter(spec.accentColor, PorterDuff.Mode.SRC_IN)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(iconPx, iconPx).apply {
                    bottomMargin = dpToPx(2)
                }
            }

            val labelView = TextView(context).apply {
                text = spec.label
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                includeFontPadding = false
                maxLines = 1
            }

            addView(iconView)
            addView(labelView)

            setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                spec.onClick()
            }
        }
    }

    private fun openMainApp(startVideo: Boolean) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            if (startVideo) {
                putExtra(MainActivity.EXTRA_START_VIDEO_FROM_EXTERNAL, true)
            }
        }
        val reqCode = if (startVideo) 9102 else 9101
        val launchedViaPendingIntent = runCatching {
            val pi = PendingIntent.getActivity(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                @Suppress("DEPRECATION")
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                pi.send(context, 0, null, null, null, null, options.toBundle())
            } else {
                pi.send()
            }
            true
        }.getOrDefault(false)

        if (!launchedViaPendingIntent) {
            runCatching { context.startActivity(intent) }
        }
    }

    private fun collapseMenu() {
        menuExpanded = false
        mainHandler.removeCallbacks(autoCollapseRunnable)
        detachRadialMenuOverlay()
        updateTimerChipVisibility()
        scheduleIdleDim()
    }

    private fun detachRadialMenuOverlay() {
        radialMenuOverlay?.let { overlay ->
            try {
                windowManager.removeView(overlay)
            } catch (_: Exception) {
            }
        }
        radialMenuOverlay = null
        radialMenuParams = null
    }

    private fun wakeOpacity() {
        mainHandler.removeCallbacks(idleDimRunnable)
        rootContainer?.animate()?.cancel()
        rootContainer?.alpha = 1f
    }

    private fun scheduleIdleDim() {
        mainHandler.removeCallbacks(idleDimRunnable)
        if (!menuExpanded) {
            mainHandler.postDelayed(idleDimRunnable, 2_500L)
        }
    }

    private fun startOverlayTimerLoop() {
        mainHandler.removeCallbacks(timerTickRunnable)
        if (rootContainer != null && latestLiveState.isRecording && latestSettings.showFloatingTimer) {
            mainHandler.post(timerTickRunnable)
        }
    }

    private fun stopOverlayTimerLoop() {
        mainHandler.removeCallbacks(timerTickRunnable)
        liveTimerChip?.visibility = View.GONE
    }

    private fun updateTimerChipVisibility() {
        val show = latestLiveState.isRecording && latestSettings.showFloatingTimer && !menuExpanded
        liveTimerChip?.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            syncTimerSideOrder()
            clampRootWithinScreen()
        }
    }

    private fun syncTimerSideOrder() {
        val rc = rootContainer ?: return
        val bubble = bubbleView ?: return
        val chip = liveTimerChip ?: return
        val params = layoutParams ?: return
        val screenW = context.resources.displayMetrics.widthPixels
        val wantLeft = (params.x + rc.width / 2) > screenW / 2
        if (wantLeft != timerPlacedOnLeft) {
            timerPlacedOnLeft = wantLeft
            rc.removeAllViews()
            if (wantLeft) {
                rc.addView(chip)
                rc.addView(bubble)
            } else {
                rc.addView(bubble)
                rc.addView(chip)
            }
        }
    }

    private fun clampRootWithinScreen() {
        val rc = rootContainer ?: return
        val params = layoutParams ?: return
        rc.post {
            val metrics = context.resources.displayMetrics
            val w = rc.width
            if (w > 0) {
                val maxX = (metrics.widthPixels - w).coerceAtLeast(0)
                if (params.x > maxX) {
                    params.x = maxX
                    updateRootLayoutSafe()
                }
            }
        }
    }

    private fun updateRootLayoutSafe() {
        val rc = rootContainer ?: return
        val params = layoutParams ?: return
        try {
            windowManager.updateViewLayout(rc, params)
        } catch (_: Exception) {
        }
    }

    private fun snapToNearestEdge(params: WindowManager.LayoutParams) {
        val rc = rootContainer ?: return
        val screenW = context.resources.displayMetrics.widthPixels
        val margin = dpToPx(6)
        val rootW = rc.width.coerceAtLeast(computeBubbleTotalPx(latestSettings.floatingButtonSizeDp))
        val snapRight = (params.x + rootW / 2) >= screenW / 2
        val targetX = if (snapRight) (screenW - rootW - margin).coerceAtLeast(0) else margin
        val startX = params.x
        ValueAnimator.ofInt(startX, targetX).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                updateRootLayoutSafe()
            }
            start()
        }
        mainHandler.postDelayed({
            syncTimerSideOrder()
            clampRootWithinScreen()
        }, 235L)
    }

    private fun removeOverlay() {
        mainHandler.removeCallbacks(autoCollapseRunnable)
        mainHandler.removeCallbacks(idleDimRunnable)
        stopOverlayTimerLoop()
        detachRadialMenuOverlay()
        bubbleView?.stopAnimator()
        rootContainer?.let { rc ->
            try {
                windowManager.removeView(rc)
            } catch (_: Exception) {
            }
        }
        rootContainer = null
        bubbleView = null
        liveTimerChip = null
        layoutParams = null
        menuExpanded = false
        lastBuiltRecordingState = null
        lastBuiltCaptureMode = null
    }

    private fun dpToPx(dp: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), context.resources.displayMetrics).toInt()

    private fun formatCompactClock(totalSec: Long): String {
        val m = totalSec / 60
        val s = totalSec % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    /**
     * Subtle frosted-glass semicircle guide arc rendered behind the radial action buttons.
     */
    private class SemicircleBackdropFrameLayout(
        context: Context,
        private val anchorX: Float,
        private val anchorY: Float,
        private val orbitRadius: Float,
        private val zone: FloatingRadialLayoutMath.RadialAnchorZone
    ) : FrameLayout(context) {
        private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                2.5f,
                context.resources.displayMetrics
            )
            strokeCap = Paint.Cap.ROUND
            color = Color.parseColor("#6694A3B8")
        }
        private val arcRect = RectF()

        init {
            setWillNotDraw(false)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            arcRect.set(
                anchorX - orbitRadius,
                anchorY - orbitRadius,
                anchorX + orbitRadius,
                anchorY + orbitRadius
            )
            val (startDeg, sweepDeg) = when (zone) {
                FloatingRadialLayoutMath.RadialAnchorZone.LEFT_EDGE -> -76f to 152f
                FloatingRadialLayoutMath.RadialAnchorZone.RIGHT_EDGE -> 104f to 152f
                FloatingRadialLayoutMath.RadialAnchorZone.CENTER_ABOVE -> -166f to 152f
                FloatingRadialLayoutMath.RadialAnchorZone.CENTER_BELOW -> 14f to 152f
            }
            canvas.drawArc(arcRect, startDeg, sweepDeg, false, arcPaint)
        }
    }

    /**
     * Compact BGAV App Icon bubble with dual staggered concentric sonar-ripple rings when recording.
     * Icon stays full crisp size (never shrunk during pulse); ripple waves expand cleanly into the 8dp halo zone.
     */
    private class FloatingBubbleCanvasView(context: Context) : View(context) {
        private var isRecording: Boolean = false
        private var isVideoMode: Boolean = false
        private var animatedEnabled: Boolean = true
        private var pulseProgress: Float = 0f
        private var pulseAnimator: ValueAnimator? = null
        private var targetIconDiameterPx: Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            32f,
            context.resources.displayMetrics
        ).toInt()

        private val appIconDrawable: Drawable? =
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round)?.mutate()
        private val clipPath = Path()

        private val sonarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#DDE2E8F0")
        }
        private val stopOverlayBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#A6090D16")
        }
        private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#EF4444")
        }
        private val rectBuf = RectF()

        fun setIconDiameterPx(diameterPx: Int) {
            targetIconDiameterPx = diameterPx
            invalidate()
        }

        fun setRecordingState(recording: Boolean, isVideo: Boolean, animated: Boolean) {
            isRecording = recording
            isVideoMode = isVideo
            animatedEnabled = animated
            if (recording && animated) {
                startAnimator()
            } else {
                stopAnimator()
                pulseProgress = 0f
            }
            invalidate()
        }

        private fun startAnimator() {
            if (pulseAnimator?.isRunning == true) return
            pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1_400L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                interpolator = LinearInterpolator()
                addUpdateListener {
                    pulseProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        fun stopAnimator() {
            pulseAnimator?.cancel()
            pulseAnimator = null
        }

        override fun onDraw(canvas: Canvas) {
            val minSide = minOf(width, height).toFloat()
            if (minSide <= 0f) return
            val cx = width / 2f
            val cy = height / 2f
            val maxR = (minSide / 2f) - 2f
            val iconR = (targetIconDiameterPx / 2f).coerceIn(minSide * 0.28f, maxR - 2f)

            if (isRecording && animatedEnabled) {
                val maxExpand = (maxR - iconR).coerceAtLeast(3f)
                val baseStroke = (iconR * 0.14f).coerceIn(2.2f, 4.5f)
                // Draw two staggered concentric expanding sonar-ripple stroke rings
                for (offset in floatArrayOf(0f, 0.5f)) {
                    val p = (pulseProgress + offset) % 1f
                    val fade = (1f - p) * (1f - p)
                    val alpha = (fade * 210f).toInt().coerceIn(0, 255)
                    val r = iconR + (p * maxExpand)
                    sonarPaint.color = Color.argb(alpha, 239, 68, 68)
                    sonarPaint.strokeWidth = (baseStroke * (1f - 0.5f * p)).coerceAtLeast(1.2f)
                    canvas.drawCircle(cx, cy, r, sonarPaint)
                }
            }

            val left = (cx - iconR).toInt()
            val top = (cy - iconR).toInt()
            val right = (cx + iconR).toInt()
            val bottom = (cy + iconR).toInt()

            // Clip & draw the real BGAV Studio App Icon cleanly at full target diameter
            canvas.save()
            clipPath.reset()
            clipPath.addCircle(cx, cy, iconR, Path.Direction.CW)
            canvas.clipPath(clipPath)
            appIconDrawable?.setBounds(left, top, right, bottom)
            appIconDrawable?.draw(canvas)

            if (isRecording) {
                canvas.drawCircle(cx, cy, iconR * 0.46f, stopOverlayBgPaint)
                val half = iconR * 0.27f
                rectBuf.set(cx - half, cy - half, cx + half, cy + half)
                corePaint.color = Color.parseColor("#FF4D4F")
                canvas.drawRoundRect(rectBuf, half * 0.34f, half * 0.34f, corePaint)
            }
            canvas.restore()

            ringPaint.strokeWidth = (iconR * 0.11f).coerceIn(1.8f, 3.8f)
            ringPaint.color = if (isRecording) {
                Color.parseColor("#FF4D4F")
            } else {
                Color.parseColor("#B3E2E8F0")
            }
            canvas.drawCircle(cx, cy, iconR, ringPaint)
        }
    }
}
