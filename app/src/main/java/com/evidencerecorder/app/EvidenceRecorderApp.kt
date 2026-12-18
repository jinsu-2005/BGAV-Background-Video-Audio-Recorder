/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.config.SettingsRepository
import com.evidencerecorder.app.data.RecordingsRepository
import com.evidencerecorder.app.data.StorageLocationResolver
import com.evidencerecorder.app.recording.FloatingOverlayController

/**
 * Lazy, lightweight DI container — zero database or Keystore IPC on cold launch.
 */
class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val storageResolver: StorageLocationResolver by lazy { StorageLocationResolver(appContext) }
    val recordingsRepository: RecordingsRepository by lazy {
        RecordingsRepository(appContext, storageResolver, settingsRepository)
    }
    val floatingOverlayController: FloatingOverlayController by lazy {
        FloatingOverlayController(appContext, settingsRepository.settingsFlow)
    }
}

class EvidenceRecorderApp : Application() {

    lateinit var container: AppContainer
        private set

    private var startedActivityCount = 0

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()

        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityStarted(activity: Activity) {
                    startedActivityCount++
                    if (startedActivityCount == 1) {
                        container.floatingOverlayController.onAppForegroundChanged(inForeground = true)
                    }
                }

                override fun onActivityStopped(activity: Activity) {
                    startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
                    if (startedActivityCount == 0) {
                        container.floatingOverlayController.onAppForegroundChanged(inForeground = false)
                    }
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            }
        )
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val recordingChannel = NotificationChannel(
            AppBranding.NOTIFICATION_CHANNEL_RECORDING,
            getString(R.string.notification_channel_recording_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_recording_desc)
            setShowBadge(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        val alertsChannel = NotificationChannel(
            AppBranding.NOTIFICATION_CHANNEL_ALERTS,
            getString(R.string.notification_channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.notification_channel_alerts_desc)
        }

        nm.createNotificationChannel(recordingChannel)
        nm.createNotificationChannel(alertsChannel)
    }
}
