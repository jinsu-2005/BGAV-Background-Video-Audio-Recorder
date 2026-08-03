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
