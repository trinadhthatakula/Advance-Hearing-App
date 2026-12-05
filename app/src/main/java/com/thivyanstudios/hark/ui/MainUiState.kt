package com.thivyanstudios.hark.ui

import com.thivyanstudios.hark.audio.model.OutputRoute

data class MainUiState(
    val isStreaming: Boolean = false,
    val hearingAidConnected: Boolean = false,
    val currentOutput: OutputRoute = OutputRoute.NONE,
    val boostGainDb: Float = 0f,    // makeup/output gain in dB (the "Boost" slider)
    val micInputGain: Float = 0f,   // mic input sensitivity in dB (the "Microphone" slider)
    val earBalance: Float = 0f,     // -1 left .. +1 right
    val noiseSuppressionLevel: Float = 0f, // 0..1
    val dynamicsLevel: Float = 0f,         // 0..1
    val ownVoiceLevel: Float = 0f,         // 0..1
    val extraLoudness: Float = 0f,         // 0..1
    val deviceVolume: Float = 0f,          // phone media volume 0..1
    val proximityFocus: Float = 0.5f,      // 0 near .. 0.5 neutral .. 1 far
    val inputDeviceOptions: List<com.thivyanstudios.hark.audio.AudioDeviceOption> = emptyList(),
    val outputDeviceOptions: List<com.thivyanstudios.hark.audio.AudioDeviceOption> = emptyList(),
    val selectedInputDeviceId: Int = -1,
    val selectedOutputDeviceId: Int = -1,
    val showTranscription: Boolean = true,
    val hapticFeedbackEnabled: Boolean = false,
    val keepScreenOn: Boolean = false,
    val bypassBluetoothChecks: Boolean = false,
    val transcriptModeEnabled: Boolean = false,
    val transcription: String = "",
    val activeSoundEvents: List<SoundEvent> = emptyList(),
    val captionStatus: com.thivyanstudios.hark.service.CaptionStatus = com.thivyanstudios.hark.service.CaptionStatus.Idle,
    val isLoading: Boolean = true,
    val history: List<com.thivyanstudios.hark.data.local.TranscriptionEntity> = emptyList()
)

data class SoundEvent(
    val label: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class AudioMeters(val microphone: Float = 0f, val playback: Float = 0f, val hue: Float = 0f)
