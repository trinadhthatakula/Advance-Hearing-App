package com.thivyanstudios.hark.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.*
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.annotation.RequiresPermission
import com.thivyanstudios.hark.R
import com.thivyanstudios.hark.audio.AudioEngine
import com.thivyanstudios.hark.audio.model.AudioEngineEvent
import com.thivyanstudios.hark.audio.model.OutputRoute
import com.thivyanstudios.hark.data.UserPreferencesRepository
import com.thivyanstudios.hark.di.IoDispatcher
import com.thivyanstudios.hark.di.MainDispatcher
import com.thivyanstudios.hark.util.HarkLog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import kotlin.math.pow

@AndroidEntryPoint
class AudioStreamingService : Service(), AudioStreamingController {

    private val binder = LocalBinder()
    
    @Inject
    lateinit var whisperModelManager: com.thivyanstudios.hark.data.WhisperModelManager

    private val _isStreaming = MutableStateFlow(false)
    override val isStreaming = _isStreaming.asStateFlow()

    private val _transcription = MutableStateFlow("")
    override val transcription = _transcription.asStateFlow()

    private val _activeSoundEvents = MutableStateFlow<List<com.thivyanstudios.hark.ui.SoundEvent>>(emptyList())
    override val activeSoundEvents = _activeSoundEvents.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    override val audioLevel = _audioLevel.asStateFlow()

    private val _soundHue = MutableStateFlow(0f)
    override val soundHue = _soundHue.asStateFlow()

    private val fullTranscript = StringBuilder()
    private var lastTranscriptionTime = 0L

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository
    
    @Inject
    lateinit var audioEngine: AudioEngine

    @Inject
    lateinit var notificationHelper: NotificationHelper

    @Inject
    @MainDispatcher
    lateinit var mainDispatcher: CoroutineDispatcher

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    private lateinit var serviceScope: CoroutineScope
    private var disableHearingAidPriority = false
    private var lastTranscriptModeEnabled: Boolean? = null
    private var lastSelectedModelId: String? = null
    private var lastUseSessionEffects: Boolean? = null
    private var allowBackground = true
    private var lastUseBuiltInMicOnly: Boolean? = null
    private var lastResolvedInputDev: Int? = null
    private var lastResolvedOutputDev: Int? = null
    private var pinnedOutputIsBuiltIn = false

    private val _hearingAidConnected = MutableStateFlow(false)
    override val hearingAidConnected = _hearingAidConnected.asStateFlow()

    private val _currentOutput = MutableStateFlow(OutputRoute.NONE)
    override val currentOutput = _currentOutput.asStateFlow()

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                HarkLog.i(TAG, "Audio focus lost, stopping streaming")
                stopStreaming()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                HarkLog.i(TAG, "Audio focus lost (duckable), continuing streaming")
                // We could lower our output volume here if we were playing audio, 
                // but since we are mainly recording/transcribing, we continue.
            }
        }
    }

    private var audioFocusRequest: AudioFocusRequest? = null

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        @RequiresPermission(allOf = [Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT])
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            HarkLog.i(TAG, "Audio devices added")
            updateOutputStatus()
            if (_isStreaming.value && hasRequiredPermissions()) {
                restartStreaming()
            }
        }

        @RequiresPermission(allOf = [Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT])
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            HarkLog.i(TAG, "Audio devices removed")
            updateOutputStatus()

            // The app is output-agnostic now: only stop if there is no usable output left
            // at all. Otherwise follow the new routing by restarting the stream.
            if (!_currentOutput.value.isConnected) {
                HarkLog.i(TAG, "No usable output remaining, stopping streaming")
                stopStreaming()
            } else if (_isStreaming.value && hasRequiredPermissions()) {
                restartStreaming()
            }
        }
    }

    private fun hasRequiredPermissions(): Boolean {
        val hasRecordAudio = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val hasBluetoothConnect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return hasRecordAudio && hasBluetoothConnect
    }

    inner class LocalBinder : Binder() {
        fun getService(): AudioStreamingController = this@AudioStreamingService
    }

    override fun onBind(intent: Intent?): IBinder {
        HarkLog.i(TAG, "onBind")
        return binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Sticky so Android recreates the service if it's killed while streaming.
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // When the app is swiped from recents: keep streaming if the user allowed
        // background running, otherwise stop cleanly.
        HarkLog.i(TAG, "onTaskRemoved (allowBackground=$allowBackground, streaming=${_isStreaming.value})")
        if (!allowBackground || !_isStreaming.value) {
            stopStreaming()
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onCreate() {
        super.onCreate()
        HarkLog.i(TAG, "onCreate")
        serviceScope = CoroutineScope(mainDispatcher + SupervisorJob())

        userPreferencesRepository.userPreferencesFlow
            .distinctUntilChanged()
            .onEach { prefs ->
                allowBackground = prefs.allowBackground

                // Mic + output device routing. A specific picked device wins (if still connected);
                // otherwise fall back to "phone mic only" (legacy toggle) or full auto. Putting the
                // mic and the speaker on DIFFERENT devices is what prevents feedback howl.
                val resolvedInput = when {
                    prefs.inputDeviceId > 0 && audioEngine.isInputDeviceConnected(prefs.inputDeviceId) -> prefs.inputDeviceId
                    prefs.useBuiltInMicOnly -> audioEngine.builtInMicId()
                    else -> -1
                }
                val resolvedOutput = if (prefs.outputDeviceId > 0 &&
                    audioEngine.isOutputDeviceConnected(prefs.outputDeviceId)) prefs.outputDeviceId else -1
                audioEngine.setInputDeviceId(resolvedInput)
                audioEngine.setOutputDeviceId(resolvedOutput)
                pinnedOutputIsBuiltIn = audioEngine.isBuiltInOutput(resolvedOutput)
                applyOutputSafety(_currentOutput.value)
                val routingChanged = (lastResolvedInputDev != null && resolvedInput != lastResolvedInputDev) ||
                    (lastResolvedOutputDev != null && resolvedOutput != lastResolvedOutputDev)
                if (routingChanged && _isStreaming.value) {
                    HarkLog.i(TAG, "Audio device routing changed (in=$resolvedInput out=$resolvedOutput), restarting stream")
                    stopStreaming()
                }
                lastResolvedInputDev = resolvedInput
                lastResolvedOutputDev = resolvedOutput
                lastUseBuiltInMicOnly = prefs.useBuiltInMicOnly

                // Slider 1.0 = FAR focus, 0.5 = neutral, 0.0 = NEAR focus.
                // Engine focus convention: +1 = emphasise NEAR, -1 = emphasise FAR.
                audioEngine.setProximityFocus((0.5f - prefs.proximityFocus) * 2f)

                val newDisablePriority = prefs.disableHearingAidPriority
                if (newDisablePriority != disableHearingAidPriority) {
                    HarkLog.i(TAG, "Hearing aid priority preference changed: $newDisablePriority")
                    disablePriorityChange(newDisablePriority)
                }

                val newTranscriptMode = prefs.transcriptModeEnabled
                if (lastTranscriptModeEnabled != null && newTranscriptMode != lastTranscriptModeEnabled) {
                    HarkLog.i(TAG, "Transcript mode changed: $newTranscriptMode, stopping stream")
                    if (_isStreaming.value) {
                        stopStreaming()
                    }
                }
                lastTranscriptModeEnabled = newTranscriptMode

                val newModelId = prefs.selectedModelId
                if (lastSelectedModelId != null && newModelId != lastSelectedModelId) {
                    HarkLog.i(TAG, "Model selection changed: $newModelId, stopping stream")
                    if (_isStreaming.value) {
                        stopStreaming()
                    }
                }
                lastSelectedModelId = newModelId

                // Boost + Extra loudness are both makeup gain in dB (LoudnessEnhancer was
                // unreliable on the Oboe path, so loudness is done in our own DSP instead).
                val gainDb = prefs.microphoneGain + prefs.extraLoudness * 6f
                val gain = 10.0.pow(gainDb / 20.0).toFloat()
                audioEngine.setMicrophoneGain(gain)
                audioEngine.setInputGain(10.0.pow(prefs.micInputGain / 20.0).toFloat())
                audioEngine.setEarBalance(prefs.earBalance)
                audioEngine.setNoiseSuppressionLevel(prefs.noiseSuppressionLevel)
                audioEngine.setDynamicsLevel(prefs.dynamicsLevel)
                audioEngine.setOwnVoiceReduction(prefs.ownVoiceLevel)
                audioEngine.setUseSessionEffects(false)
                audioEngine.setTranscriptModeEnabled(prefs.transcriptModeEnabled)
            }
            .launchIn(serviceScope)
            
        audioEngine.events.receiveAsFlow()
            .onEach { event ->
                when(event) {
                    is AudioEngineEvent.NoiseSuppressorAvailability -> {
                        if (!event.isAvailable) {
                            HarkLog.w(TAG, "Noise suppressor not available")
                            audioEngine.sendError(getString(R.string.noise_suppression_not_available))
                        }
                    }
                    is AudioEngineEvent.DynamicsProcessingAvailability -> {
                        if (!event.isAvailable) {
                            HarkLog.w(TAG, "Dynamics processing not available")
                            audioEngine.sendError(getString(R.string.dynamics_processing_not_available))
                        }
                    }
                }
            }
            .launchIn(serviceScope)

        // Stop streaming if model library changes (download or delete)
        whisperModelManager.modelStoreUpdateTrigger
            .onEach {
                if (_isStreaming.value) {
                    HarkLog.i(TAG, "Model library changed, stopping stream")
                    stopStreaming()
                }
            }
            .launchIn(serviceScope)

        keepCpuAwakeWhileStreaming()
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))
        updateOutputStatus()
    }

    private fun keepCpuAwakeWhileStreaming() {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Hark::AudioStreamingWakeLock")
        wakeLock.setReferenceCounted(false)
        serviceScope.launch {
            isStreaming.collectLatest { streaming ->
                if (!streaming) return@collectLatest
                try {
                    // Renew before expiry so long, screen-off listening sessions keep running.
                    while (isStreaming.value) {
                        wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
                        delay(WAKE_LOCK_TIMEOUT_MS / 2)
                    }
                } finally {
                    if (wakeLock.isHeld) wakeLock.release()
                }
            }
        }
    }

    private fun disablePriorityChange(newDisablePriority: Boolean) {
        disableHearingAidPriority = newDisablePriority
        if (_isStreaming.value) {
            stopStreaming()
        }
        updateOutputStatus()
    }

    /**
     * Classify the currently-active audio output (speaker / wired / USB / BT / hearing aid)
     * and expose it plus a simple "is any output connected" flag. The app is output-agnostic:
     * any output device is valid; the route just tells the UI how "live" it can be.
     */
    private fun updateOutputStatus() {
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val route = OutputRoute.fromConnectedTypes(devices.map { it.type })
        HarkLog.i(TAG, "Active output route: ${route.label} (${route.latencyClass}, ${route.approxLatencyMs})")
        _currentOutput.value = route
        applyOutputSafety(route)
        _hearingAidConnected.value = route.isConnected
    }

    /**
     * The phone's own loudspeaker and earpiece sit in the same body as the microphone, so
     * playing the amplified mic through them feeds back. On those routes the monitor is
     * muted: capture, meters, captions and recording keep working, nothing is played.
     */
    private fun applyOutputSafety(route: OutputRoute) {
        val unsafe = !route.isConnected || pinnedOutputIsBuiltIn ||
            route.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ||
            route.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        audioEngine.setOutputMuted(unsafe)
        if (unsafe && _isStreaming.value) {
            audioEngine.sendError("No earphones connected: sound output is muted to prevent feedback.")
        }
    }

    @RequiresPermission(allOf = [Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT])
    private fun restartStreaming() {
        HarkLog.i(TAG, "Restarting streaming")
        if (_isStreaming.value) {
            stopStreaming()
            startStreaming()
        }
    }

    @RequiresPermission(allOf = [Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT])
    @SuppressLint("ForegroundServiceType")
    override fun startStreaming() {
        if (_isStreaming.value) return

        if (!requestAudioFocus()) {
            HarkLog.w(TAG, "Could not acquire audio focus, aborting start")
            return
        }
        
        HarkLog.i(TAG, "Starting streaming")
        _isStreaming.value = true
        applyOutputSafety(_currentOutput.value)

        // Make sure the system mic isn't muted, and stay in NORMAL mode (not a comms/call
        // mode that would gate the uplink mic).
        runCatching {
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            if (am.isMicrophoneMute) am.isMicrophoneMute = false
            am.mode = AudioManager.MODE_NORMAL
            // The media volume is the user's. It is never changed here: an earlier version
            // lifted it to 80 % on start, which with the phone speaker as output produced a
            // painful feedback burst.
        }

        serviceScope.launch {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    startForeground(
                        NOTIFICATION_ID, 
                        notificationHelper.createNotification(),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notificationHelper.createNotification())
                }
                
                withContext(ioDispatcher) {
                    audioEngine.start()
                    if (!audioEngine.isStreaming.value) {
                        // The native engine refused to start: stop cleanly instead of
                        // showing a running stream that plays nothing.
                        withContext(mainDispatcher) { stopStreaming() }
                        return@withContext
                    }
                    // Only run Whisper if transcription is enabled in Settings — otherwise
                    // don't load the model or run the loop (and don't show "Whisper is running").
                    val transcribe = userPreferencesRepository.userPreferencesFlow.first().showTranscription
                    if (transcribe) {
                        prepareWhisper()
                        startTranscriptionLoop()
                    }
                    startLevelMonitoringLoop()
                }
            } catch (e: Exception) {
                HarkLog.e(TAG, "Failed to start streaming", e)
                stopStreaming()
            }
        }
    }

    private suspend fun prepareWhisper() = withContext(ioDispatcher) {
        val prefs = userPreferencesRepository.userPreferencesFlow.first()
        val modelId = prefs.selectedModelId
        val model = whisperModelManager.availableModels.find { it.id == modelId } ?: whisperModelManager.availableModels.first()
        
        val modelFile = File(filesDir, model.fileName)
        
        // It's a downloaded model
        if (!whisperModelManager.isModelDownloaded(model)) {
            HarkLog.i(TAG, "No model downloaded, skipping Whisper initialization.")
            return@withContext
        }
        
        if (!modelFile.exists()) {
            HarkLog.e(TAG, "Whisper model file not found: ${modelFile.absolutePath}")
            audioEngine.sendError(getString(R.string.error_model_file_corrupt))
            return@withContext
        }

        HarkLog.i(TAG, "Initializing Whisper with model: ${modelFile.absolutePath}")
        val success = audioEngine.initWhisper(modelFile.absolutePath)
        if (!success) {
            HarkLog.e(TAG, "Failed to initialize Whisper")
            audioEngine.sendError(getString(R.string.error_whisper_init_failed))
        }
    }

    override fun clearTranscription() {
        fullTranscript.setLength(0)
        _transcription.value = ""
        _activeSoundEvents.value = emptyList()
    }

    private fun updateSoundEvents(transcription: String) {
        val currentEvents = _activeSoundEvents.value.toMutableList()
        val now = System.currentTimeMillis()
        
        // Remove events older than 3 seconds
        currentEvents.removeAll { now - it.timestamp > 3000 }

        val lowerText = transcription.lowercase()
        val detectedLabels = mutableListOf<String>()

        if (lowerText.contains("[music]") || lowerText.contains("♪")) detectedLabels.add("Music")
        if (lowerText.contains("[laughing]") || lowerText.contains("(laughter)")) detectedLabels.add("Laughter")
        if (lowerText.contains("[clapping]") || lowerText.contains("[applause]")) detectedLabels.add("Applause")
        if (lowerText.contains("[doorbell]")) detectedLabels.add("Doorbell")
        if (lowerText.contains("[dog barking]")) detectedLabels.add("Dog Bark")
        if (lowerText.contains("[siren]")) detectedLabels.add("Siren")

        detectedLabels.forEach { label ->
            if (currentEvents.none { it.label == label }) {
                currentEvents.add(com.thivyanstudios.hark.ui.SoundEvent(label, now))
            } else {
                // Update timestamp for existing event to keep it alive
                val index = currentEvents.indexOfFirst { it.label == label }
                currentEvents[index] = currentEvents[index].copy(timestamp = now)
            }
        }

        _activeSoundEvents.value = currentEvents
    }

    private fun startLevelMonitoringLoop() {
        serviceScope.launch(ioDispatcher) {
            while (_isStreaming.value) {
                _audioLevel.value = audioEngine.getTranscriptionLevel()
                _soundHue.value = audioEngine.getSoundHue()
                kotlinx.coroutines.delay(50) // 20fps for UI smoothness
            }
        }
    }

    private fun startTranscriptionLoop() {
        serviceScope.launch(ioDispatcher) {
            // Get current preferences
            var threads = 4
            var language = "en"
            var translate = false
            var silenceThreshold = 0.005f

            // Subscribe to preference changes
            launch {
                userPreferencesRepository.userPreferencesFlow.collect { prefs ->
                    threads = prefs.whisperThreads
                    language = prefs.whisperLanguage
                    translate = prefs.whisperTranslate
                    silenceThreshold = prefs.silenceThreshold
                }
            }

            // Increased buffer to 15 seconds to handle potential processing delays
            val maxBufferSize = 16000 * 15 
            val audioBuffer = FloatArray(maxBufferSize)
            var accumulatedSamples = 0
            
            fullTranscript.setLength(0)
            
            while (_isStreaming.value) {
                // 1. Read available data from the native FIFO
                val spaceRemaining = maxBufferSize - accumulatedSamples
                if (spaceRemaining > 0) {
                    val read = audioEngine.readTranscriptionData(audioBuffer, accumulatedSamples, spaceRemaining)
                    if (read > 0) {
                        accumulatedSamples += read
                    }
                }
                
                // 2. Decide if we should transcribe
                if (accumulatedSamples >= 16000) { 
                    val currentLevel = _audioLevel.value
                    
                    // If it's too quiet, we treat the audio as a "buffer" but don't transcribe yet.
                    // This prevents hallucinated text during silence.
                    if (currentLevel < silenceThreshold) {
                        // If we've been quiet for a while (e.g. 3 seconds of accumulated quiet audio),
                        // we start discarding the oldest parts of the buffer to keep context fresh
                        // but not too old.
                        if (accumulatedSamples > 48000) {
                             val keepSamples = 16000 // Keep last 1 second
                             System.arraycopy(audioBuffer, accumulatedSamples - keepSamples, audioBuffer, 0, keepSamples)
                             accumulatedSamples = keepSamples
                        }
                        kotlinx.coroutines.delay(500)
                        continue
                    }

                    val startTime = System.currentTimeMillis()
                    val audioToProcess = audioBuffer.copyOfRange(0, accumulatedSamples)
                    
                    val result = audioEngine.transcribe(
                        audioData = audioToProcess,
                        threads = threads,
                        language = language,
                        translate = translate
                    )
                    val duration = System.currentTimeMillis() - startTime
                    
                    // Basic sound event detection based on Whisper results
                    updateSoundEvents(result)

                    val isSilence = result.contains("[SILENCE]") || result.contains("[EMPTY]")
                    val isNoResult = result.contains("[NO_RESULT]")
                    val isError = result.startsWith("ERROR")
                    
                    if (!isError && !isSilence && !isNoResult && result.isNotBlank()) {
                        val cleanedResult = result.trim()
                        if (cleanedResult.isNotEmpty()) {
                            if (fullTranscript.isNotEmpty()) {
                                fullTranscript.append(" ")
                            }
                            fullTranscript.append(cleanedResult)
                            _transcription.value = fullTranscript.toString()
                            lastTranscriptionTime = System.currentTimeMillis()
                        }
                        // On success, we consume all audio used
                        accumulatedSamples = 0
                    } else if (isSilence || isNoResult) {
                        // If it's silent/empty, we don't want the buffer to grow indefinitely.
                        if (accumulatedSamples >= 40000) {
                            val keepSamples = 8000 // 500ms
                            System.arraycopy(audioBuffer, accumulatedSamples - keepSamples, audioBuffer, 0, keepSamples)
                            accumulatedSamples = keepSamples
                        }
                    } else if (accumulatedSamples >= maxBufferSize - 16000) {
                        val discardSize = maxBufferSize / 2
                        System.arraycopy(audioBuffer, discardSize, audioBuffer, 0, maxBufferSize - discardSize)
                        accumulatedSamples = maxBufferSize - discardSize
                        HarkLog.w(TAG, "Transcription buffer overflow, discarding old data.")
                    }
                    
                    val loopDelay = if (duration > 1000) 100L else 300L
                    kotlinx.coroutines.delay(loopDelay)
                } else {
                    kotlinx.coroutines.delay(200)
                }
            }
        }
    }

    override fun stopStreaming() {
        if (!_isStreaming.value) return
        
        HarkLog.i(TAG, "Stopping streaming")
        _isStreaming.value = false
        abandonAudioFocus()
        
        fullTranscript.setLength(0)
        _transcription.value = ""
        _audioLevel.value = 0f

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }

        serviceScope.launch {
            withContext(ioDispatcher) {
                audioEngine.stop()
                audioEngine.releaseWhisper()
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(attributes)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(audioFocusChangeListener)
            .build()
        audioFocusRequest = request
        return audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        audioFocusRequest = null
    }

    override fun onDestroy() {
        HarkLog.i(TAG, "onDestroy")
        stopStreaming()
        serviceScope.cancel()
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AudioStreamingService"
        private const val NOTIFICATION_ID = 1
        private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L
    }
}
