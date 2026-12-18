/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.evidencerecorder.app.BuildConfig
import com.evidencerecorder.app.EvidenceRecorderApp
import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.config.AppThemeMode
import com.evidencerecorder.app.config.AudioProfile
import com.evidencerecorder.app.config.AutoSplitInterval
import com.evidencerecorder.app.config.CameraLensPreference
import com.evidencerecorder.app.config.RecorderSettings
import com.evidencerecorder.app.config.VideoCodecPreference
import com.evidencerecorder.app.config.VideoQualityProfile
import com.evidencerecorder.app.data.DeviceStorageSnapshot
import com.evidencerecorder.app.data.RecordedFileItem
import com.evidencerecorder.app.recording.CameraPreviewHub
import com.evidencerecorder.app.recording.CameraZoomState
import com.evidencerecorder.app.recording.CaptureMode
import com.evidencerecorder.app.recording.CodecCapabilityInspector
import com.evidencerecorder.app.recording.EncoderCapabilityReport
import com.evidencerecorder.app.recording.EvidenceRecordingService
import com.evidencerecorder.app.recording.LiveRecordingState
import com.evidencerecorder.app.ui.components.DeviceSpecFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as EvidenceRecorderApp).container
    private val settingsRepo = container.settingsRepository
    val recordingsRepo = container.recordingsRepository

    val liveRecordingState: StateFlow<LiveRecordingState> = EvidenceRecordingService.liveState
    val zoomState: StateFlow<CameraZoomState> = CameraPreviewHub.zoomState

    val settings: StateFlow<RecorderSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), RecorderSettings())

    val recordings: StateFlow<List<RecordedFileItem>> = recordingsRepo.recordings
    val storageSnapshot: StateFlow<DeviceStorageSnapshot> = recordingsRepo.storageSnapshot

    private val _selectedModeBeforeStart = MutableStateFlow(CaptureMode.AUDIO)
    val selectedModeBeforeStart: StateFlow<CaptureMode> = _selectedModeBeforeStart.asStateFlow()

    private val _selectedLens = MutableStateFlow(CameraLensPreference.BACK)
    val selectedLens: StateFlow<CameraLensPreference> = _selectedLens.asStateFlow()

    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    private val _encoderReport = MutableStateFlow<EncoderCapabilityReport?>(null)
    val encoderReport: StateFlow<EncoderCapabilityReport?> = _encoderReport.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val snap = settingsRepo.getSnapshot()
            _selectedLens.value = snap.cameraLens
            _selectedModeBeforeStart.value = if (liveRecordingState.value.isRecording) {
                liveRecordingState.value.captureMode
            } else {
                snap.lastCaptureMode
            }
            recordingsRepo.refresh()
            _encoderReport.value = runCatching { CodecCapabilityInspector.inspect() }.getOrNull()
        }

        viewModelScope.launch {
            liveRecordingState.collect { st ->
                if (st.isRecording) {
                    _selectedModeBeforeStart.value = st.captureMode
                    _selectedLens.value = st.cameraLens
                }
            }
        }
    }

    fun refreshRecordings() {
        viewModelScope.launch { recordingsRepo.refresh() }
    }

    fun postUiMessage(msg: String) {
        _uiMessage.value = msg
    }

    fun clearUiMessage() {
        _uiMessage.value = null
    }

    fun selectMode(mode: CaptureMode) {
        _selectedModeBeforeStart.value = mode
        viewModelScope.launch { settingsRepo.setLastCaptureMode(mode) }
        if (liveRecordingState.value.isRecording) {
            EvidenceRecordingService.switchCaptureMode(getApplication(), mode)
        }
    }

    fun flipCameraLens() {
        val current = if (liveRecordingState.value.isRecording) {
            liveRecordingState.value.cameraLens
        } else {
            _selectedLens.value
        }
        val next = if (current == CameraLensPreference.BACK) {
            CameraLensPreference.FRONT
        } else {
            CameraLensPreference.BACK
        }
        _selectedLens.value = next
        CameraPreviewHub.resetZoomToDefault()
        viewModelScope.launch { settingsRepo.setCameraLens(next) }
        if (liveRecordingState.value.isRecording) {
            EvidenceRecordingService.switchCameraLens(getApplication(), next)
        }
    }

    fun setZoomRatio(zoom: Float) {
        CameraPreviewHub.setZoomRatio(zoom)
    }

    fun startRecording(mode: CaptureMode = _selectedModeBeforeStart.value) {
        _selectedModeBeforeStart.value = mode
        val lens = _selectedLens.value
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepo.setLastCaptureMode(mode)
            if (mode.usesCamera) {
                CameraPreviewHub.prepareForRecordingStartSync()
            }
            EvidenceRecordingService.startRecording(getApplication(), mode, lens)
        }
    }

    fun stopRecording() {
        val preservedMode = if (liveRecordingState.value.isRecording) {
            liveRecordingState.value.captureMode
        } else {
            _selectedModeBeforeStart.value
        }
        _selectedModeBeforeStart.value = preservedMode
        viewModelScope.launch { settingsRepo.setLastCaptureMode(preservedMode) }
        EvidenceRecordingService.stopRecording(getApplication())
    }

    fun setLivePreviewVisibility(visible: Boolean) {
        viewModelScope.launch { settingsRepo.setShowVideoPreview(visible) }
        EvidenceRecordingService.setLivePreviewVisible(getApplication(), visible)
    }

    fun applyCustomSaveTreeUri(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val mappedPath = recordingsRepo.storageResolver.resolveTreeUriToFilePath(treeUri).orEmpty()
            settingsRepo.setCustomSaveLocation(treeUri.toString(), mappedPath)
            recordingsRepo.refresh()
            _uiMessage.value = "Save folder updated"
        }
    }

    fun resetSaveLocationToDefault() {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepo.resetSaveLocationToDefault()
            recordingsRepo.refresh()
            _uiMessage.value = "Reset to default BGAV Recorder folder"
        }
    }

    fun renameRecording(item: RecordedFileItem, newBaseName: String) {
        viewModelScope.launch {
            val ok = recordingsRepo.renameRecording(item, newBaseName)
            _uiMessage.value = if (ok) "Renamed file" else "Could not rename file"
        }
    }

    fun deleteRecording(item: RecordedFileItem) {
        viewModelScope.launch {
            val ok = recordingsRepo.deleteRecording(item)
            _uiMessage.value = if (ok) "Deleted ${item.name}" else "Could not delete file"
        }
    }

    fun deleteRecordings(items: List<RecordedFileItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val deleted = recordingsRepo.deleteRecordings(items)
            _uiMessage.value = if (deleted == 1) "Deleted 1 recording" else "Deleted $deleted recordings"
        }
    }

    fun buildDeviceDebugInfoText(): String {
        val enc = _encoderReport.value
        val curSettings = settings.value
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else null
        val displayDevice = DeviceSpecFormatter.formatDeviceDisplayName(Build.MANUFACTURER, Build.MODEL)
        val chipsetAbi = DeviceSpecFormatter.formatChipsetAndAbi(socModel, Build.SUPPORTED_ABIS.firstOrNull())
        return buildString {
            appendLine("App: ${AppBranding.APP_FULL_NAME} v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE} • ${BuildConfig.DIST_CHANNEL})")
            appendLine("Device: $displayDevice")
            appendLine("Model / Codename: ${Build.BRAND} / ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Chipset / ABI: $chipsetAbi")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Build ID: ${Build.DISPLAY}")
            appendLine("Storage: ${recordingsRepo.storageResolver.readableFolderPath(curSettings)}")
            appendLine("Video Encoder: ${enc?.preferredVideoLabel ?: "Unknown"}")
            append("Network Permission: Zero (100% Offline APK)")
        }
    }

    fun hasAllFilesAccess(): Boolean = recordingsRepo.storageResolver.hasAllFilesAccess()

    fun setThemeMode(mode: AppThemeMode) { viewModelScope.launch { settingsRepo.setThemeMode(mode) } }
    fun setUseDynamicColor(enabled: Boolean) { viewModelScope.launch { settingsRepo.setUseDynamicColor(enabled) } }
    fun setAudioProfile(profile: AudioProfile) { viewModelScope.launch { settingsRepo.setAudioProfile(profile) } }
    fun setVideoProfile(profile: VideoQualityProfile) { viewModelScope.launch { settingsRepo.setVideoProfile(profile) } }
    fun setVideoCodec(codec: VideoCodecPreference) { viewModelScope.launch { settingsRepo.setVideoCodec(codec) } }
    fun setAutoSplitInterval(interval: AutoSplitInterval) { viewModelScope.launch { settingsRepo.setAutoSplitInterval(interval) } }
    fun setLowStorageAlertGb(gb: Int) { viewModelScope.launch { settingsRepo.setLowStorageAlertGb(gb) } }
    fun setFloatingButtonEnabled(enabled: Boolean) { viewModelScope.launch { settingsRepo.setFloatingButtonEnabled(enabled) } }
    fun setFloatingButtonSizeDp(dp: Int) { viewModelScope.launch { settingsRepo.setFloatingButtonSizeDp(dp) } }
    fun setFloatingButtonAnimated(animated: Boolean) { viewModelScope.launch { settingsRepo.setFloatingButtonAnimated(animated) } }
    fun setShowFloatingTimer(show: Boolean) { viewModelScope.launch { settingsRepo.setShowFloatingTimer(show) } }
    fun dismissOnboarding() { viewModelScope.launch { settingsRepo.setOnboardingDismissed(true) } }
    fun markPermissionsRequested(permissions: Collection<String>) {
        viewModelScope.launch { settingsRepo.markPermissionsRequested(permissions) }
    }
}
