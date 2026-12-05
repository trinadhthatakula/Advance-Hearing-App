package com.thivyanstudios.hark.audio

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import com.thivyanstudios.hark.audio.model.AudioEngineEvent
import com.thivyanstudios.hark.audio.model.AudioProcessingConfig
import com.thivyanstudios.hark.audio.processor.AudioProcessor
import com.thivyanstudios.hark.audio.stream.AudioStreamManager
import com.thivyanstudios.hark.util.HarkLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class AudioDevices(val inputs: List<AudioDeviceOption> = emptyList(), val outputs: List<AudioDeviceOption> = emptyList())

/** A selectable audio device. id matches AudioDeviceInfo.id; id == AUTO means system default. */
data class AudioDeviceOption(val id: Int, val label: String, val type: Int = 0) {
    companion object { const val AUTO = -1 }
}

/**
 * Orchestrates audio processing between Native (Oboe/C++) and Java/Kotlin fallbacks.
 * Also handles Whisper AI transcription lifecycle.
 */
@Singleton
class AudioEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioProcessor: AudioProcessor,
    private val streamManager: AudioStreamManager,
    val events: Channel<AudioEngineEvent>
) {
    private val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var isNativeLibraryLoaded = false
    
    // Native handle to the C++ HarkAudioEngine instance
    private var nativeHandle: Long = 0

    private val _errorEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val errorEvents = _errorEvents.asSharedFlow()

    private var currentConfig = AudioProcessingConfig()

    // Platform LoudnessEnhancer (boost beyond 100%) attached to the Oboe output session.
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var useSessionEffects = false
    private var pendingExtraLoudness = 0f   // 0..1

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()
    // One owner across service re-creation, including the previous session's teardown.
    val sessionMutex = kotlinx.coroutines.sync.Mutex()
    private val _devices = MutableStateFlow(AudioDevices())
    val devices = _devices.asStateFlow()

    fun refreshDevices() {
        _devices.value = AudioDevices(connectedInputDeviceOptions(), connectedOutputDeviceOptions())
    }

    val mediaVolume = kotlinx.coroutines.flow.callbackFlow {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { trySend(getDeviceVolume()) }
        }
        context.contentResolver.registerContentObserver(android.provider.Settings.System.CONTENT_URI, true, observer)
        trySend(getDeviceVolume())
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.distinctUntilChanged()

    init {
        loadNativeLibrary()
    }

    private fun loadNativeLibrary() {
        if (isNativeLibraryLoaded) return
        try {
            System.loadLibrary("hark")
            nativeHandle = nativeCreate()
            isNativeLibraryLoaded = nativeHandle != 0L
            if (isNativeLibraryLoaded) {
                HarkLog.i(TAG, "Native library loaded and engine created: $nativeHandle")
            }
        } catch (e: Exception) {
            HarkLog.e(TAG, "Failed to load native library", e)
        }
    }

    fun start() {
        if (_isStreaming.value) return
        
        if (!isNativeLibraryLoaded) {
            loadNativeLibrary()
        }

        val sampleRate = getOptimalSampleRate()
        val framesPerBurst = getOptimalFramesPerBurst()

        _isStreaming.value = true
        
        var success = false
        if (isNativeLibraryLoaded && nativeHandle != 0L) {
            try {
                success = nativeStart(nativeHandle, sampleRate, framesPerBurst)
            } catch (e: UnsatisfiedLinkError) {
                HarkLog.e(TAG, "Native start failed", e)
            }
        }

        if (success) {
            attachLoudnessEnhancer()
        }

        if (!success) {
            // No fallback engine: the old Kotlin one was a raw mic-to-output loop with no
            // limiter or noise handling, and on the phone speaker it fed back at full
            // volume. If the native engine cannot start, play nothing and say so.
            HarkLog.e(TAG, "Native audio engine failed to start; not streaming")
            sendError("Audio engine could not start. Nothing is being played.")
            _isStreaming.value = false
        }
    }

    private fun getOptimalSampleRate(): Int {
        return audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48000
    }

    private fun getOptimalFramesPerBurst(): Int {
        return audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull() ?: 192
    }

    @Synchronized
    fun stop() {
        if (!_isStreaming.value) return
        _isStreaming.value = false

        stopRecording()
        try { loudnessEnhancer?.release() } catch (_: Exception) {}
        loudnessEnhancer = null

        if (isNativeLibraryLoaded && nativeHandle != 0L) {
            try {
                nativeStop(nativeHandle)
            } catch (e: UnsatisfiedLinkError) {
                HarkLog.e(TAG, "Native stop failed", e)
            }
        }
        streamManager.stop()
        audioProcessor.release()
    }
    
    fun sendError(message: String) {
        _errorEvents.tryEmit(message)
    }

    /** Set the phone's media (STREAM_MUSIC) volume from a 0..1 fraction. */
    fun setDeviceVolume(fraction: Float) {
        try {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val v = (fraction.coerceIn(0f, 1f) * max).roundToInt()
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
        } catch (e: Exception) {
            HarkLog.w(TAG, "setDeviceVolume failed: ${e.message}")
        }
    }

    /** Current media volume as a 0..1 fraction. */
    fun getDeviceVolume(): Float {
        return try {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (max <= 0) 0f else audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
        } catch (e: Exception) { 0f }
    }

    // --- Configuration Methods ---

    fun setMicrophoneGain(gain: Float) {
        currentConfig = currentConfig.copy(microphoneGain = gain)
        applyToNative { nativeSetMicrophoneGain(it, gain) }
        streamManager.updateConfig(currentConfig)
    }

    fun setAmbientGain(gain: Float) {
        currentConfig = currentConfig.copy(ambientGain = gain)
        applyToNative { nativeSetAmbientGain(it, gain) }
        streamManager.updateConfig(currentConfig)
    }

    /** Mic input sensitivity (linear), applied before processing. */
    fun setInputGain(gain: Float) {
        applyToNative { nativeSetInputGain(it, gain) }
    }

    /** Pin the mic input device (<=0 = auto/system default). Applies on next stream start. */
    fun setInputDeviceId(deviceId: Int) {
        applyToNative { nativeSetInputDeviceId(it, deviceId) }
    }

    /** Pin the output device (<=0 = auto/system default). Applies on next stream start. */
    fun setOutputDeviceId(deviceId: Int) {
        applyToNative { nativeSetOutputDeviceId(it, deviceId) }
    }

    private fun deviceTypeLabel(type: Int): String = when (type) {
        android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Phone mic"
        android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone speaker"
        android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth (mic/call)"
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
        android.media.AudioDeviceInfo.TYPE_USB_HEADSET, android.media.AudioDeviceInfo.TYPE_USB_DEVICE,
        android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
        android.media.AudioDeviceInfo.TYPE_HEARING_AID -> "Hearing aid"
        else -> if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            (type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET ||
             type == android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER)) "Bluetooth LE" else "Other"
    }

    /** Selectable input (mic) devices, each with its AudioDeviceInfo id. */
    fun connectedInputDeviceOptions(): List<AudioDeviceOption> = try {
        audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .map { AudioDeviceOption(it.id, "${it.productName} • ${deviceTypeLabel(it.type)}", it.type) }
            .distinctBy { it.id }
    } catch (e: Exception) { emptyList() }

    /** Selectable output (sound) devices, each with its AudioDeviceInfo id. */
    fun connectedOutputDeviceOptions(): List<AudioDeviceOption> = try {
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type != android.media.AudioDeviceInfo.TYPE_TELEPHONY }
            .map { AudioDeviceOption(it.id, "${it.productName} • ${deviceTypeLabel(it.type)}", it.type) }
            .distinctBy { it.id }
    } catch (e: Exception) { emptyList() }

    fun setNoiseSuppressionEnabled(enabled: Boolean) {
        setNoiseSuppressionLevel(if (enabled) 1f else 0f)
    }

    fun setDynamicsProcessingEnabled(enabled: Boolean) {
        setDynamicsLevel(if (enabled) 1f else 0f)
    }

    /** 0..1 amount of noise suppression (HPF blend + gate strength + denoiser). */
    fun setNoiseSuppressionLevel(amount: Float) {
        val a = amount.coerceIn(0f, 1f)
        currentConfig = currentConfig.copy(noiseSuppressionEnabled = a > 0f)
        applyToNative { nativeSetNoiseSuppressionLevel(it, a) }
        streamManager.updateConfig(currentConfig)
    }

    /** 0..1 depth of WDRC dynamic compression (lifts quiet sounds, caps loud). */
    fun setDynamicsLevel(amount: Float) {
        val a = amount.coerceIn(0f, 1f)
        currentConfig = currentConfig.copy(dynamicsProcessingEnabled = a > 0f)
        applyToNative { nativeSetDynamicsLevel(it, a) }
        streamManager.updateConfig(currentConfig)
    }

    fun setTranscriptModeEnabled(enabled: Boolean) {
        applyToNative { nativeSetTranscriptModeEnabled(it, enabled) }
    }

    /** -1.0 = full left ear, 0 = centred, +1.0 = full right ear. */
    fun setEarBalance(balance: Float) {
        applyToNative { nativeSetEarBalance(it, balance.coerceIn(-1f, 1f)) }
    }

    /** Linear amplitude gate threshold (0 disables). */
    fun setNoiseGate(threshold: Float) {
        applyToNative { nativeSetNoiseGate(it, threshold) }
    }

    /** Mic focus: -1 = far (e.g. a TV), 0 = neutral, +1 = near (own voice). */
    fun setProximityFocus(focus: Float) {
        applyToNative { nativeSetProximityFocus(it, focus.coerceIn(-1f, 1f)) }
    }

    fun routedOutput() = applyToNativeInt { nativeRoutedOutput(it) }
    fun approveOutput(id: Int) = applyToNative { nativeApproveOutput(it, id) }
    fun playbackLevel() = if (nativeHandle != 0L) nativePlaybackLevel(nativeHandle) else 0f

    /** 0..1 depth of own-voice reduction (turns down sound much louder than a talker). */
    fun setOwnVoiceReduction(amount: Float) {
        applyToNative { nativeSetOwnVoiceReduction(it, amount.coerceIn(0f, 1f)) }
    }

    /**
     * Enable allocation of an output audio session so the platform LoudnessEnhancer can
     * attach. Must be set BEFORE start() to take effect (changes the Oboe stream config).
     */
    fun setUseSessionEffects(enabled: Boolean) {
        useSessionEffects = enabled
        applyToNative { nativeSetUseSessionEffects(it, enabled) }
    }

    /** Extra loudness 0..1 -> LoudnessEnhancer target gain (0..4000 mB ≈ +40 dB). */
    fun setExtraLoudness(level: Float) {
        pendingExtraLoudness = level.coerceIn(0f, 1f)
        applyLoudness()
    }

    private fun attachLoudnessEnhancer() {
        // Only when opted in and the native side actually allocated a session id.
        if (!useSessionEffects) return
        val sessionId = applyToNativeInt { nativeGetOutputSessionId(it) }
        if (sessionId <= 0) {
            HarkLog.w(TAG, "No output session id; LoudnessEnhancer not attached")
            return
        }
        try {
            loudnessEnhancer?.release()
            loudnessEnhancer = LoudnessEnhancer(sessionId)
            HarkLog.i(TAG, "LoudnessEnhancer attached to session $sessionId")
            applyLoudness()
        } catch (e: Exception) {
            HarkLog.e(TAG, "LoudnessEnhancer attach failed", e)
            loudnessEnhancer = null
        }
    }

    private fun applyLoudness() {
        val le = loudnessEnhancer ?: return
        try {
            if (pendingExtraLoudness > 0f) {
                le.setTargetGain((pendingExtraLoudness * 4000f).toInt()) // mB
                le.setEnabled(true)
            } else {
                le.setEnabled(false)
            }
        } catch (e: Exception) {
            HarkLog.e(TAG, "LoudnessEnhancer apply failed", e)
        }
    }

    // --- Transcription Data Access ---

    fun readTranscriptionData(target: FloatArray, offset: Int = 0, numFrames: Int = target.size): Int {
        if (isNativeLibraryLoaded && nativeHandle != 0L) {
            return try {
                nativeReadTranscriptionData(nativeHandle, target, offset, numFrames)
            } catch (e: UnsatisfiedLinkError) { 0 }
        }
        return 0
    }

    fun getTranscriptionLevel(): Float {
        if (isNativeLibraryLoaded && nativeHandle != 0L) {
            return try {
                nativeGetTranscriptionLevel(nativeHandle)
            } catch (e: UnsatisfiedLinkError) { 0.0f }
        }
        return 0.0f
    }

    /** 0..1 "sound character" hue (ZCR proxy): low = tonal (music/voice), high = noise. */
    fun getSoundHue(): Float {
        if (isNativeLibraryLoaded && nativeHandle != 0L) {
            return try { nativeGetSoundHue(nativeHandle) } catch (e: UnsatisfiedLinkError) { 0.0f }
        }
        return 0.0f
    }

    // --- Whisper AI Bridge ---

    fun interruptInference() { if (isNativeLibraryLoaded) nativeSetInferenceInterrupted(true) }
    fun allowInference() { if (isNativeLibraryLoaded) nativeSetInferenceInterrupted(false) }
    private external fun nativeSetInferenceInterrupted(interrupted: Boolean)

    fun initWhisper(modelPath: String): Boolean {
        if (!isNativeLibraryLoaded) return false
        return try {
            nativeInitWhisper(modelPath)
        } catch (e: UnsatisfiedLinkError) { false }
    }

    fun transcribe(audioData: FloatArray, threads: Int, language: String, translate: Boolean): String {
        if (!isNativeLibraryLoaded) return "ERROR: Lib not loaded"
        return try {
            nativeTranscribe(audioData, audioData.size, threads, language, translate)
        } catch (e: UnsatisfiedLinkError) { "ERROR: JNI fail" }
    }

    fun releaseWhisper() {
        if (isNativeLibraryLoaded) {
            try { nativeReleaseWhisper() } catch (_: UnsatisfiedLinkError) {}
        }
    }

    private inline fun applyToNative(action: (Long) -> Unit) {
        if (isNativeLibraryLoaded && nativeHandle != 0L) {
            try { action(nativeHandle) } catch (_: UnsatisfiedLinkError) {}
        }
    }

    // --- Diagnostic WAV recording (raw mic + processed output) ---

    @Synchronized
    fun startRecording() {
        if (_isRecording.value || !_isStreaming.value) return
        val dir = File(context.filesDir, "recordings/${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val mic = File(dir, "mic_input.wav")
        val out = File(dir, "processed_output.wav")
        val rate = getOptimalSampleRate()
        var ok = false
        applyToNative { ok = nativeStartRecording(it, mic.absolutePath, out.absolutePath, rate) }
        if (ok) {
            _isRecording.value = true
            HarkLog.i(TAG, "Recording to ${dir.absolutePath}")
        } else {
            dir.deleteRecursively()
            sendError("Could not start recording")
        }
    }

    @Synchronized
    fun stopRecording() {
        if (!_isRecording.value) return
        applyToNative { nativeStopRecording(it) }
        _isRecording.value = false
    }

    /** Share the recorded WAV files (mic + processed output) via a chooser. */
    fun recordedTakes(): List<File> {
        stopRecording()
        val dirs = File(context.filesDir, "recordings").listFiles().orEmpty().toList() + File(context.filesDir, "debug")
        return dirs.filter { dir -> recordingFiles(dir).isNotEmpty() }.sortedByDescending { it.lastModified() }
    }

    private fun recordingFiles(dir: File) = listOf("mic_input.wav", "processed_output.wav")
        .map { File(dir, it) }.filter { it.length() > 44 }

    fun exportRecordings(dir: File) {
        val files = recordingFiles(dir)
        if (files.isEmpty()) { sendError("No recording to export yet — record first."); return }
        try {
            val uris = ArrayList<Uri>(files.map {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
            })
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "audio/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(intent, "Export recordings")
                    .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            )
        } catch (e: Exception) {
            HarkLog.e(TAG, "Export failed", e)
            sendError("Export failed: ${e.message}")
        }
    }

    private inline fun applyToNativeInt(action: (Long) -> Int): Int {
        if (isNativeLibraryLoaded && nativeHandle != 0L) {
            return try { action(nativeHandle) } catch (_: UnsatisfiedLinkError) { -1 }
        }
        return -1
    }

    // --- Native Definitions ---

    private external fun nativeCreate(): Long
    private external fun nativeDelete(handle: Long)
    private external fun nativeStart(handle: Long, sampleRate: Int, framesPerBurst: Int): Boolean
    private external fun nativeStop(handle: Long)
    private external fun nativeSetMicrophoneGain(handle: Long, gain: Float)
    private external fun nativeSetInputGain(handle: Long, gain: Float)
    private external fun nativeSetInputDeviceId(handle: Long, deviceId: Int)
    private external fun nativeSetOutputDeviceId(handle: Long, deviceId: Int)
    private external fun nativeSetAmbientGain(handle: Long, gain: Float)
    private external fun nativeSetNoiseSuppressionEnabled(handle: Long, enabled: Boolean)
    private external fun nativeSetDynamicsProcessingEnabled(handle: Long, enabled: Boolean)
    private external fun nativeSetTranscriptModeEnabled(handle: Long, enabled: Boolean)
    private external fun nativeSetEarBalance(handle: Long, balance: Float)
    private external fun nativeSetNoiseGate(handle: Long, threshold: Float)
    private external fun nativeSetNoiseSuppressionLevel(handle: Long, amount: Float)
    private external fun nativeSetDynamicsLevel(handle: Long, amount: Float)
    private external fun nativeSetUseSessionEffects(handle: Long, enabled: Boolean)
    private external fun nativeGetOutputSessionId(handle: Long): Int
    private external fun nativeStartRecording(handle: Long, micPath: String, outPath: String, rate: Int): Boolean
    private external fun nativeStopRecording(handle: Long)
    private external fun nativeSetProximityFocus(handle: Long, focus: Float)
    private external fun nativeSetOwnVoiceReduction(handle: Long, amount: Float)
    private external fun nativeApproveOutput(handle: Long, device: Int)
    private external fun nativeRoutedOutput(handle: Long): Int
    private external fun nativePlaybackLevel(handle: Long): Float
    private external fun nativeReadTranscriptionData(handle: Long, target: FloatArray, offset: Int, numFrames: Int): Int
    private external fun nativeGetTranscriptionLevel(handle: Long): Float
    private external fun nativeGetSoundHue(handle: Long): Float

    private external fun nativeInitWhisper(modelPath: String): Boolean
    private external fun nativeTranscribe(audioData: FloatArray, len: Int, threads: Int, language: String, translate: Boolean): String
    private external fun nativeReleaseWhisper()

    companion object {
        const val DISCONNECTED_ROUTE = -2
        private const val TAG = "AudioEngine"
    }
}
