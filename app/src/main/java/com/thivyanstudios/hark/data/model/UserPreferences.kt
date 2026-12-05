package com.thivyanstudios.hark.data.model

import com.thivyanstudios.hark.util.Constants

data class UserPreferences(
    val hapticFeedbackEnabled: Boolean = false,
    val keepScreenOn: Boolean = false,
    val disableHearingAidPriority: Boolean = false,
    val microphoneGain: Float = Constants.Preferences.DEFAULT_GAIN,
    val micInputGain: Float = 0f,          // mic sensitivity in dB (the "Microphone" slider)
    val earBalance: Float = 0f, // -1 = full left, 0 = centre, +1 = full right
    val noiseSuppressionEnabled: Boolean = false,
    val dynamicsProcessingEnabled: Boolean = false,
    val noiseSuppressionLevel: Float = 0.75f, // 0..1 amount (Home slider) — ON by default for clean voice
    val dynamicsLevel: Float = 0.6f,          // 0..1 WDRC depth (Home slider) — lifts quiet/small voices
    val ownVoiceLevel: Float = 0.5f,          // 0..1 own-voice reduction (Home slider)
    val extraLoudness: Float = 0f,         // 0..1 platform LoudnessEnhancer (>100% boost)
    val bypassBluetoothChecks: Boolean = false,
    val transcriptModeEnabled: Boolean = false,
    val showTranscription: Boolean = true,  // capture live captions and show the Transcribe tab
    val allowBackground: Boolean = true,     // keep streaming when the app is closed
    val useBuiltInMicOnly: Boolean = true,   // phone mic by default: a headset mic sits at the wearer, not the talker
    val inputDeviceId: Int = -1,             // AudioDeviceInfo id for the mic; -1 = automatic
    val outputDeviceId: Int = -1,            // AudioDeviceInfo id for output; -1 = automatic
    val proximityFocus: Float = 0.5f,        // 0 = near focus, 0.5 = neutral, 1 = far focus
    val whisperThreads: Int = 4,
    val whisperLanguage: String = "en",
    val whisperTranslate: Boolean = false,
    val silenceThreshold: Float = 0.005f,
    val transcriptionFontSize: Float = 22f,
    val selectedModelId: String = "ggml-base-q8_0"
)
