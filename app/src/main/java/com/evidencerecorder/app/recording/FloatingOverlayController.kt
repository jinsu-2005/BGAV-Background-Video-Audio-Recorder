/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.recording

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat
import com.evidencerecorder.app.R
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
import android.widget.LinearLayout
import android.widget.TextView
import com.evidencerecorder.app.config.RecorderSettings
import com.evidencerecorder.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Ultra-lightweight (<50 KB RAM) native Canvas background floating quick-control widget.
 * Features:
 *  • Custom size (44..76 dp), optional breathing pulse & magnetic edge snap
 *  • Auto-dimming to 65% opacity after 2.5s untouched so underlying apps stay readable
 *  • Attached live recording timer badge (`● 00:42 • VID`) while active
 *  • Tap-to-expand studio capsule (`Stop`, `Flip`, `Audio`/`Video`, `Open`, `Hide`)
 */
class FloatingOverlayController(
    private val context: Context,
    private val settingsFlow: Flow<RecorderSettings>
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var latestSettings: RecorderSettings = RecorderSettings()
    private var latestLiveState: LiveRecordingState = LiveRecordingState()
    private var appInBackground: Boolean = false
    private var dismissedForCurrentBackgroundVisit: Boolean = false
    private var menuExpanded: Boolean = false

    private var rootContainer: LinearLayout? = null
    private var bubbleView: FloatingBubbleCanvasView? = null
    private var liveTimerChip: TextView? = null
    private var actionMenuContainer: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private val autoCollapseRunnable = Runnable {
        if (menuExpanded) {
            menuExpanded = false
            updateActionMenuVisibility()
            scheduleIdleDim()
        }
    }

    private val idleDimRunnable = Runnable {
        if (!menuExpanded) {
            rootContainer?.animate()?.alpha(0.65f)?.setDuration(260L)?.start()
        }
    }

    private val timerTickRunnable = object : Runnable {
        override fun run() {
            if (rootContainer == null || !latestLiveState.isRecording) {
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
            mainHandler.postDelayed(this, 1_000L)
        }
    }

    init {
        scope.launch {
            settingsFlow.collect { s ->
                latestSettings = s
                syncVisibilityAndAppearance()
            }
        }
        scope.launch {
            EvidenceRecordingService.liveState.collect { st ->
                val wasRecording = latestLiveState.isRecording
                latestLiveState = st
                bubbleView?.setRecordingState(
                    recording = st.isRecording,
                    isVideo = st.captureMode.usesCamera,
                    animated = latestSettings.floatingButtonAnimated
                )
                if (menuExpanded) {
                    rebuildActionMenuButtons()
                }
                if (st.isRecording && !wasRecording) {
                    startOverlayTimerLoop()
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
                menuExpanded = false
                dismissedForCurrentBackgroundVisit = false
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
            val sizePx = dpToPx(latestSettings.floatingButtonSizeDp)
            bubbleView?.let { bv ->
                val lp = bv.layoutParams
                if (lp.width != sizePx || lp.height != sizePx) {
                    lp.width = sizePx
                    lp.height = sizePx
                    bv.layoutParams = lp
                }
                bv.setRecordingState(
                    recording = latestLiveState.isRecording,
                    isVideo = latestLiveState.captureMode.usesCamera,
                    animated = latestSettings.floatingButtonAnimated
                )
            }
            rootContainer?.let { rc ->
                layoutParams?.let { params ->
                    try {
                        windowManager.updateViewLayout(rc, params)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private fun attachOverlay() {
        val sizePx = dpToPx(latestSettings.floatingButtonSizeDp)
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            alpha = 1f
        }

        val bubble = FloatingBubbleCanvasView(context).apply {
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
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
            setPadding(dpToPx(9), dpToPx(5), dpToPx(9), dpToPx(5))
            visibility = View.GONE
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(14).toFloat()
                setColor(Color.parseColor("#E67F1D1D"))
                setStroke(dpToPx(1), Color.parseColor("#FFEF4444"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dpToPx(6)
            }
            setOnClickListener {
                wakeOpacity()
                toggleMenu()
            }
        }

        val menu = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dpToPx(6), dpToPx(5), dpToPx(6), dpToPx(5))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(24).toFloat()
                setColor(Color.parseColor("#F00B1120"))
                setStroke(dpToPx(1), Color.parseColor("#4494A3B8"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dpToPx(8)
            }
        }

        container.addView(bubble)
        container.addView(timerBadge)
        container.addView(menu)

        val metrics = context.resources.displayMetrics
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dpToPx(12)
            y = (metrics.heightPixels * 0.38f).toInt()
        }

        attachDragAndTapListener(bubble, params)

        rootContainer = container
        bubbleView = bubble
        liveTimerChip = timerBadge
        actionMenuContainer = menu
        layoutParams = params

        rebuildActionMenuButtons()

        try {
            windowManager.addView(container, params)
            if (latestLiveState.isRecording) {
                startOverlayTimerLoop()
            }
            scheduleIdleDim()
        } catch (_: Exception) {
            rootContainer = null
            bubbleView = null
            liveTimerChip = null
            actionMenuContainer = null
            layoutParams = null
        }
    }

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
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        val metrics = context.resources.displayMetrics
                        params.x = (initialX + dx).coerceIn(0, metrics.widthPixels - v.width)
                        params.y = (initialY + dy).coerceIn(dpToPx(36), metrics.heightPixels - v.height - dpToPx(48))
                        rootContainer?.let { rc ->
                            try {
                                windowManager.updateViewLayout(rc, params)
                            } catch (_: Exception) {
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        toggleMenu()
                    } else {
                        if (latestSettings.floatingButtonAnimated) {
                            snapToNearestEdge(params, v.width)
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
        menuExpanded = !menuExpanded
        rebuildActionMenuButtons()
        updateActionMenuVisibility()
        mainHandler.removeCallbacks(autoCollapseRunnable)
        if (menuExpanded) {
            wakeOpacity()
            mainHandler.postDelayed(autoCollapseRunnable, 4_500L)
        } else {
            scheduleIdleDim()
        }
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
        if (rootContainer != null && latestLiveState.isRecording) {
            mainHandler.post(timerTickRunnable)
        }
    }

    private fun stopOverlayTimerLoop() {
        mainHandler.removeCallbacks(timerTickRunnable)
        liveTimerChip?.visibility = View.GONE
    }

    private fun snapToNearestEdge(params: WindowManager.LayoutParams, bubbleWidth: Int) {
        val screenW = context.resources.displayMetrics.widthPixels
        val margin = dpToPx(10)
        val targetX = if (params.x + bubbleWidth / 2 < screenW / 2) margin else (screenW - bubbleWidth - margin)
        val startX = params.x
        ValueAnimator.ofInt(startX, targetX).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                rootContainer?.let { rc ->
                    try {
                        windowManager.updateViewLayout(rc, params)
                    } catch (_: Exception) {
                    }
                }
            }
            start()
        }
    }

    private fun rebuildActionMenuButtons() {
        val menu = actionMenuContainer ?: return
        menu.removeAllViews()

        if (latestLiveState.isRecording) {
            menu.addView(createPillChip("Stop", Color.parseColor("#DC2626")) {
                EvidenceRecordingService.stopRecording(context)
                collapseMenu()
            })
            if (latestLiveState.captureMode.usesCamera) {
                menu.addView(createPillChip("Flip", Color.parseColor("#1D4ED8")) {
                    EvidenceRecordingService.toggleCameraLens(context)
                    collapseMenu()
                })
                menu.addView(createPillChip("Audio", Color.parseColor("#0F766E")) {
                    EvidenceRecordingService.switchCaptureMode(context, CaptureMode.AUDIO)
                    collapseMenu()
                })
            } else {
                menu.addView(createPillChip("Video", Color.parseColor("#2563EB")) {
                    openMainApp(startVideo = true)
                    collapseMenu()
                })
            }
            menu.addView(createPillChip("Open", Color.parseColor("#334155")) {
                openMainApp(startVideo = false)
                collapseMenu()
            })
        } else {
            menu.addView(createPillChip("Audio", Color.parseColor("#0F766E")) {
                EvidenceRecordingService.startRecording(
                    context,
                    CaptureMode.AUDIO,
                    latestSettings.cameraLens
                )
                collapseMenu()
            })
            menu.addView(createPillChip("Video", Color.parseColor("#2563EB")) {
                openMainApp(startVideo = true)
                collapseMenu()
            })
            menu.addView(createPillChip("Open", Color.parseColor("#334155")) {
                openMainApp(startVideo = false)
                collapseMenu()
            })
            menu.addView(createPillChip("✕", Color.parseColor("#1E293B")) {
                dismissedForCurrentBackgroundVisit = true
                removeOverlay()
            })
        }
    }

    private fun createPillChip(label: String, bgColor: Int, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dpToPx(11), dpToPx(6), dpToPx(11), dpToPx(6))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(16).toFloat()
                setColor(bgColor)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dpToPx(3)
                marginEnd = dpToPx(3)
            }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onClick()
            }
        }
    }

    private fun openMainApp(startVideo: Boolean) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (startVideo) {
                putExtra(MainActivity.EXTRA_START_VIDEO_FROM_EXTERNAL, true)
            }
        }
        context.startActivity(intent)
    }

    private fun collapseMenu() {
        menuExpanded = false
        mainHandler.removeCallbacks(autoCollapseRunnable)
        updateActionMenuVisibility()
        scheduleIdleDim()
    }

    private fun updateActionMenuVisibility() {
        actionMenuContainer?.visibility = if (menuExpanded) View.VISIBLE else View.GONE
        if (latestLiveState.isRecording) {
            liveTimerChip?.visibility = if (menuExpanded) View.GONE else View.VISIBLE
        } else {
            liveTimerChip?.visibility = View.GONE
        }
    }

    private fun removeOverlay() {
        mainHandler.removeCallbacks(autoCollapseRunnable)
        mainHandler.removeCallbacks(idleDimRunnable)
        stopOverlayTimerLoop()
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
        actionMenuContainer = null
        layoutParams = null
        menuExpanded = false
    }

    private fun dpToPx(dp: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), context.resources.displayMetrics).toInt()

    private fun formatCompactClock(totalSec: Long): String {
        val m = totalSec / 60
        val s = totalSec % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    private class FloatingBubbleCanvasView(context: Context) : View(context) {
        private var isRecording: Boolean = false
        private var isVideoMode: Boolean = false
        private var animatedEnabled: Boolean = true
        private var pulseProgress: Float = 0f
        private var pulseAnimator: ValueAnimator? = null

        private val appIconDrawable: Drawable? =
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round)?.mutate()
        private val clipPath = Path()

        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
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
                duration = 1_050L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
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
            val outerPad = (minSide * 0.045f).coerceAtLeast(1.5f)
            val radius = (minSide / 2f) - outerPad

            if (isRecording && animatedEnabled) {
                haloPaint.color = Color.argb((45 + (pulseProgress * 85).toInt()), 239, 68, 68)
                canvas.drawCircle(cx, cy, radius, haloPaint)
            }

            val iconR = radius * if (isRecording && animatedEnabled) 0.86f else 0.94f
            val left = (cx - iconR).toInt()
            val top = (cy - iconR).toInt()
            val right = (cx + iconR).toInt()
            val bottom = (cy + iconR).toInt()

            // Clip & draw the real BGAV Studio App Icon cleanly at any size (28dp..72dp)
            canvas.save()
            clipPath.reset()
            clipPath.addCircle(cx, cy, iconR, Path.Direction.CW)
            canvas.clipPath(clipPath)
            appIconDrawable?.setBounds(left, top, right, bottom)
            appIconDrawable?.draw(canvas)

            if (isRecording) {
                // Subtle translucent stop glyph over center core so active recording state is unmistakable
                canvas.drawCircle(cx, cy, iconR * 0.48f, stopOverlayBgPaint)
                val half = iconR * 0.28f
                rectBuf.set(cx - half, cy - half, cx + half, cy + half)
                corePaint.color = Color.parseColor("#FF4D4F")
                canvas.drawRoundRect(rectBuf, half * 0.34f, half * 0.34f, corePaint)
            }
            canvas.restore()

            // Crisp scaled glass rim around the app icon
            ringPaint.strokeWidth = (minSide * 0.055f).coerceIn(1.8f, 4.5f)
            ringPaint.color = if (isRecording) {
                Color.parseColor("#FF4D4F")
            } else {
                Color.parseColor("#88E2E8F0")
            }
            canvas.drawCircle(cx, cy, iconR, ringPaint)
        }
    }
}
