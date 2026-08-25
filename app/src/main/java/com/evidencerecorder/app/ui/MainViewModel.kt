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
import com.evidencerecorder.app.recording.CaptureMode
import com.evidencerecorder.app.recording.CodecCapabilityInspector
import com.evidencerecorder.app.recording.EncoderCapabilityReport
import com.evidencerecorder.app.recording.EvidenceRecordingService
import com.evidencerecorder.app.recording.LiveRecordingState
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

    val settings: StateFlow<RecorderSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), RecorderSettings())

    val recordings: StateFlow<List<RecordedFileItem>> = recordingsRepo.recordings
    val storageSnapshot: StateFlow<DeviceStorageSnapshot> = recordingsRepo.storageSnapshot

    private val _selectedModeBeforeStart = MutableStateFlow(CaptureMode.AUDIO)
    val selectedModeBeforeStart: StateFlow<CaptureMode> = _selectedModeBeforeStart.asStateFlow()

    private val _selectedLens = MutableStateFlow(CameraLensPreference.BACK)
    val selectedLens: StateFlow<CameraLensPreference> = _selectedLens.asStateFlow()

