package com.thivyanstudios.hark.ui.viewmodel

import android.Manifest
import androidx.annotation.RequiresPermission
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thivyanstudios.hark.audio.AudioEngine
import com.thivyanstudios.hark.data.UserPreferencesRepository
import com.thivyanstudios.hark.service.AudioServiceManager
import com.thivyanstudios.hark.ui.MainUiState
import com.thivyanstudios.hark.util.Constants
import com.thivyanstudios.hark.util.HarkLog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import com.thivyanstudios.hark.ui.AudioMeters
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MainViewModel @Inject constructor(
    private val audioServiceManager: AudioServiceManager,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val transcriptionRepository: com.thivyanstudios.hark.data.TranscriptionRepository,
    private val audioEngine: AudioEngine
) : ViewModel() {

    private val _snackbarChannel = Channel<String>()
    val snackbarEvents = _snackbarChannel.receiveAsFlow()

    init {
        // QC: Listen for errors from the audio engine and bridge them to snackbars
        audioEngine.errorEvents
            .onEach { message ->
                HarkLog.e("MainViewModel", "AudioEngine error: $message")
                _snackbarChannel.send(message)
            }
            .launchIn(viewModelScope)
    }

    private val listening = SharingStarted.WhileSubscribed(Constants.Preferences.TIMEOUT_MILLIS)
    private val preferences = combine(userPreferencesRepository.userPreferencesFlow, audioEngine.devices, audioEngine.mediaVolume) { prefs, devices, volume ->
        MainUiState(
            boostGainDb = prefs.microphoneGain,
            micInputGain = prefs.micInputGain,
            earBalance = prefs.earBalance,
            noiseSuppressionLevel = prefs.noiseSuppressionLevel,
            dynamicsLevel = prefs.dynamicsLevel,
            ownVoiceLevel = prefs.ownVoiceLevel,
            extraLoudness = prefs.extraLoudness,
            deviceVolume = volume,
            proximityFocus = prefs.proximityFocus,
            inputDeviceOptions = devices.inputs,
            outputDeviceOptions = devices.outputs,
            selectedInputDeviceId = prefs.inputDeviceId,
            selectedOutputDeviceId = prefs.outputDeviceId,
            showTranscription = prefs.showTranscription,
            hapticFeedbackEnabled = prefs.hapticFeedbackEnabled,
            keepScreenOn = prefs.keepScreenOn,
            bypassBluetoothChecks = prefs.bypassBluetoothChecks,
            transcriptModeEnabled = prefs.transcriptModeEnabled,
            isLoading = false
        )
    }

    private val savedState = combine(preferences, transcriptionRepository.allTranscriptions) { state, history ->
        state.copy(history = history)
    }

    val uiState = audioServiceManager.service.flatMapLatest { service ->
        if (service == null) return@flatMapLatest savedState
        val live = combine(service.isStreaming, service.currentOutput, service.transcription, service.activeSoundEvents, service.captionStatus) {
            streaming, route, text, events, captions ->
            MainUiState(isStreaming = streaming, currentOutput = route, transcription = text,
                activeSoundEvents = events, captionStatus = captions)
        }
        combine(savedState, live) { state, session ->
            state.copy(isStreaming = session.isStreaming, currentOutput = session.currentOutput,
                hearingAidConnected = session.currentOutput.isConnected, transcription = session.transcription,
                activeSoundEvents = session.activeSoundEvents, captionStatus = session.captionStatus)
        }
    }.stateIn(viewModelScope, listening, MainUiState())

    val meters = audioServiceManager.service.flatMapLatest { service ->
        if (service == null) flowOf(AudioMeters())
        else combine(service.audioLevel, service.playbackLevel, service.soundHue, ::AudioMeters)
    }.stateIn(viewModelScope, listening, AudioMeters())

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun toggleStreaming(noOutputMessage: String) {
        val service = audioServiceManager.service.value
        if (service != null) {
            if (service.isStreaming.value) {
                HarkLog.i("MainViewModel", "Requesting to stop streaming")
                service.stopStreaming()
            } else {
                // Output-agnostic: stream to whatever output is connected (speaker, wired,
                // USB, BT, hearing aid). In transcript mode there is no audio output at all,
                // so it is always allowed. Only block if there is genuinely no output device.
                val hasOutput = service.currentOutput.value.isConnected
                if (uiState.value.transcriptModeEnabled || hasOutput) {
                    HarkLog.i(
                        "MainViewModel",
                        "Requesting to start streaming (output=${service.currentOutput.value.label})"
                    )
                    service.startStreaming()
                } else {
                    HarkLog.w("MainViewModel", "Streaming requested but no output device available")
                    viewModelScope.launch {
                        _snackbarChannel.send(noOutputMessage)
                    }
                }
            }
        } else {
            HarkLog.e("MainViewModel", "Toggle streaming failed: Service is null")
        }
    }

    /** Live "Boost" control (microphone gain in dB). Persisted; the service applies it to the engine. */
    fun setBoostGain(db: Float) {
        viewModelScope.launch { userPreferencesRepository.setMicrophoneGain(db) }
    }

    /** Live per-ear balance: -1 = full left, 0 = centre, +1 = full right. */
    fun setEarBalance(balance: Float) {
        viewModelScope.launch { userPreferencesRepository.setEarBalance(balance) }
    }

    /** Live noise-suppression amount (0..1). */
    fun setNoiseSuppression(level: Float) {
        viewModelScope.launch { userPreferencesRepository.setNoiseSuppressionLevel(level) }
    }

    /** Live dynamic-compression depth (0..1). */
    fun setDynamics(level: Float) {
        viewModelScope.launch { userPreferencesRepository.setDynamicsLevel(level) }
    }

    /** Live own-voice reduction depth (0..1). */
    fun setOwnVoice(level: Float) {
        viewModelScope.launch { userPreferencesRepository.setOwnVoiceLevel(level) }
    }

    /** Live extra loudness (0..1) via the platform LoudnessEnhancer (boost beyond 100%). */
    fun setExtraLoudness(level: Float) {
        viewModelScope.launch { userPreferencesRepository.setExtraLoudness(level) }
    }

    /** Live mic focus: 0 = near (your own voice), 0.5 = neutral, 1 = far (e.g. a TV). */
    fun setProximityFocus(focus: Float) {
        viewModelScope.launch { userPreferencesRepository.setProximityFocus(focus) }
    }

    /** Raise/lower the phone's media volume (0..1). */
    fun setDeviceVolume(fraction: Float) {
        audioEngine.setDeviceVolume(fraction)
    }

    /** Mic input sensitivity in dB (the "Microphone" slider). */
    fun setMicGain(db: Float) {
        viewModelScope.launch { userPreferencesRepository.setMicInputGain(db) }
    }

    /** Pick the mic input device (-1 = automatic). Persisted; the service re-routes on change. */
    fun setInputDevice(id: Int) {
        viewModelScope.launch { userPreferencesRepository.setInputDeviceId(id) }
    }

    /** Pick the sound output device (-1 = automatic). Persisted; the service re-routes on change. */
    fun setOutputDevice(id: Int) {
        viewModelScope.launch { userPreferencesRepository.setOutputDeviceId(id) }
    }

    /** Reset all Home audio sliders to their defaults. */
    fun resetAudioControls() {
        viewModelScope.launch { userPreferencesRepository.resetAudioControls() }
    }

    /** Diagnostic recording (raw mic + processed output to WAV) — active only while streaming. */
    val isRecording: StateFlow<Boolean> = audioEngine.isRecording

    fun toggleRecording() {
        if (audioEngine.isRecording.value) audioEngine.stopRecording() else audioEngine.startRecording()
    }

    fun recordedTakes() = audioEngine.recordedTakes()
    fun exportRecording(dir: java.io.File) = audioEngine.exportRecordings(dir)

    fun showMessage(message: String) {
        HarkLog.i("MainViewModel", "Showing status message")
        viewModelScope.launch {
            _snackbarChannel.send(message)
        }
    }

    fun clearTranscription() = audioServiceManager.service.value?.clearTranscription()
    fun saveTranscription() = audioServiceManager.service.value?.saveTranscription()

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch {
            transcriptionRepository.delete(id)
        }
    }

    fun deleteAllHistory() {
        viewModelScope.launch {
            transcriptionRepository.deleteAll()
        }
    }

}
