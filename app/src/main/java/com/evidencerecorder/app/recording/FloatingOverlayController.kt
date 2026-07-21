package com.evidencerecorder.app.recording

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
