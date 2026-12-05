package com.thivyanstudios.hark.service

import com.thivyanstudios.hark.audio.model.OutputRoute
import com.thivyanstudios.hark.ui.SoundEvent
import kotlinx.coroutines.flow.StateFlow

/**
 * Interface defining the capabilities of the Audio Streaming Service exposed to clients.
 * This improves encapsulation by hiding the Android Service lifecycle methods and implementation details.
 */
enum class CaptionStatus {
    Idle, Missing, Loading, Ready, Failed;

    fun description(): String = when (this) {
        Idle -> "Start listening to enable live captions"
        Missing -> "Download or select a caption model in Settings"
        Loading -> "Loading caption model…"
        Ready -> "Live captions ready"
        Failed -> "Caption model failed to load. Select or download another in Settings."
    }
}

interface AudioStreamingController {
    val isStreaming: StateFlow<Boolean>

    /**
     * True when any usable audio output is connected. (Kept for backward compatibility;
     * the app no longer requires a hearing aid — any output works. Prefer [currentOutput].)
     */
    val hearingAidConnected: StateFlow<Boolean>

    /** The currently-active output route with its latency class / live-usability. */
    val currentOutput: StateFlow<OutputRoute>

    val transcription: StateFlow<String>
    val activeSoundEvents: StateFlow<List<SoundEvent>>
    val audioLevel: StateFlow<Float>
    val captionStatus: StateFlow<CaptionStatus>
    val playbackLevel: StateFlow<Float>
    val soundHue: StateFlow<Float>

    fun startStreaming()
    fun stopStreaming()
    fun saveTranscription()
    fun clearTranscription()
}
