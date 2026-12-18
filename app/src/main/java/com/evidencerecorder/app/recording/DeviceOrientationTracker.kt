/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.recording

import android.content.Context
import android.view.OrientationEventListener
import kotlin.math.abs

/**
 * Tracks physical device clockwise tilt (0, 90, 180, 270 degrees) with 25-degree quadrant
 * hysteresis and computes the exact ISO-BMFF / MP4 `tkhd` orientation angle for Rear & Front Camera2 sensors.
 */
class DeviceOrientationTracker(context: Context) {

    companion object {
        private const val HYSTERESIS_DEGREES = 25

        @Volatile
        var latestClockwiseDegrees: Int = 0
            internal set

        /**
         * Computes the MP4 track rotation metadata (0, 90, 180, or 270) required so recorded video
         * plays back upright regardless of portrait/landscape hold or front/rear camera sensor mounting.
         *
         * @param sensorOrientation CameraCharacteristics.SENSOR_ORIENTATION (typically 90 rear, 270 front)
         * @param isFrontFacing true for LENS_FACING_FRONT, false for LENS_FACING_BACK
         * @param deviceClockwiseDegrees OrientationEventListener clockwise tilt rounded to 0/90/180/270
         */
        fun computeMp4OrientationDegrees(
            sensorOrientation: Int,
            isFrontFacing: Boolean,
            deviceClockwiseDegrees: Int
        ): Int {
            val normSensor = (((sensorOrientation % 360) + 360) % 360 / 90) * 90
            val normDevice = (((deviceClockwiseDegrees % 360) + 360) % 360 / 90) * 90
            val raw = if (isFrontFacing) {
                (normSensor - normDevice + 360) % 360
            } else {
                (normSensor + normDevice) % 360
            }
            return when (((raw % 360) + 360) % 360) {
                90 -> 90
                180 -> 180
                270 -> 270
                else -> 0
            }
        }

        fun quantizeWithHysteresis(rawDegrees: Int, currentQuadrant: Int): Int {
            if (rawDegrees == OrientationEventListener.ORIENTATION_UNKNOWN || rawDegrees < 0) {
                return currentQuadrant
            }
            val deg = ((rawDegrees % 360) + 360) % 360
            val distToCurrent = angularDistance(deg, currentQuadrant)
            if (distToCurrent <= 45 + HYSTERESIS_DEGREES) {
                return currentQuadrant
            }
            return when {
                deg >= 315 || deg < 45 -> 0
                deg in 45..134 -> 90
                deg in 135..224 -> 180
                else -> 270
            }
        }

        private fun angularDistance(a: Int, b: Int): Int {
            val diff = abs(a - b) % 360
            return if (diff > 180) 360 - diff else diff
        }
    }

    @Volatile
    var currentClockwiseDegrees: Int = 0
        private set

    private val listener: OrientationEventListener = object : OrientationEventListener(context.applicationContext) {
        override fun onOrientationChanged(orientation: Int) {
            if (orientation == ORIENTATION_UNKNOWN) return
            val next = quantizeWithHysteresis(orientation, currentClockwiseDegrees)
            currentClockwiseDegrees = next
            latestClockwiseDegrees = next
        }
    }

    fun start() {
        try {
            if (listener.canDetectOrientation()) {
                listener.enable()
            }
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            listener.disable()
        } catch (_: Exception) {
        }
    }
}
