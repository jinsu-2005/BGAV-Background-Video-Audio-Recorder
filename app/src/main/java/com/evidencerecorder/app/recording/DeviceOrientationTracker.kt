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
