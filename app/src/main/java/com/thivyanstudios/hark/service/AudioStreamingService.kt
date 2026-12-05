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
import com.thivyanstudios.hark.R
import com.thivyanstudios.hark.audio.AudioEngine
import com.thivyanstudios.hark.audio.model.AudioEngineEvent
import com.thivyanstudios.hark.audio.model.OutputRoute
import com.thivyanstudios.hark.data.UserPreferencesRepository
import com.thivyanstudios.hark.di.IoDispatcher
import com.thivyanstudios.hark.di.MainDispatcher
import com.thivyanstudios.hark.util.HarkLog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.sync.withLock
import com.thivyanstudios.hark.data.TranscriptionRepository
import com.thivyanstudios.hark.data.model.UserPreferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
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

    override val transcription get() = history.transcription

    private val _activeSoundEvents = MutableStateFlow<List<com.thivyanstudios.hark.ui.SoundEvent>>(emptyList())
    override val activeSoundEvents = _activeSoundEvents.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    override val audioLevel = _audioLevel.asStateFlow()

    private val _soundHue = MutableStateFlow(0f)
    override val soundHue = _soundHue.asStateFlow()

    private val _captionStatus = MutableStateFlow(CaptionStatus.Idle)
    override val captionStatus = _captionStatus.asStateFlow()
    private val _playbackLevel = MutableStateFlow(0f)
    override val playbackLevel = _playbackLevel.asStateFlow()
    private val requestedSession = MutableStateFlow<Long?>(null)
    private var sequence = 0L
    @Volatile private var captionRevision = 0L
    @Volatile private var preferences = UserPreferences()

    @Inject lateinit var history: TranscriptionRepository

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
    private var allowBackground = true
    private var configured = false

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
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = devicesChanged()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = devicesChanged()
    }

    private fun devicesChanged() {
        audioEngine.approveOutput(0)
        audioEngine.refreshDevices()
        configureDevices()
        if (_isStreaming.value) restartStreaming() else showAvailableOutput()
    }

    private fun configureDevices() {
        val devices = audioEngine.devices.value
        val input = devices.inputs.find { it.id == preferences.inputDeviceId }
            ?: devices.inputs.firstOrNull { preferences.useBuiltInMicOnly && it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        audioEngine.setInputDeviceId(input?.id ?: -1)
        audioEngine.setOutputDeviceId(devices.outputs.find { it.id == preferences.outputDeviceId }?.id ?: -1)
    }

    private fun showAvailableOutput() {
        _currentOutput.value = OutputRoute.fromConnectedTypes(audioEngine.devices.value.outputs.map { it.type })
        _hearingAidConnected.value = _currentOutput.value.isConnected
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

                val old = preferences
                preferences = prefs
                val routingChanged = old.inputDeviceId != prefs.inputDeviceId ||
                    old.outputDeviceId != prefs.outputDeviceId || old.useBuiltInMicOnly != prefs.useBuiltInMicOnly
                if (routingChanged || !configured) configureDevices()
                if (_isStreaming.value && (routingChanged || !configured || old.showTranscription != prefs.showTranscription ||
                        old.selectedModelId != prefs.selectedModelId || old.transcriptModeEnabled != prefs.transcriptModeEnabled)) {
                    restartStreaming()
                }
                configured = true

                // Slider 1.0 = FAR focus, 0.5 = neutral, 0.0 = NEAR focus.
                // Engine focus convention: +1 = emphasise NEAR, -1 = emphasise FAR.
                audioEngine.setProximityFocus((0.5f - prefs.proximityFocus) * 2f)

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

        whisperModelManager.modelStoreUpdateTrigger.drop(1).onEach {
            if (_isStreaming.value && preferences.showTranscription) restartStreaming()
        }.launchIn(serviceScope)

        // collectLatest joins the previous session and all its workers before opening another.
        serviceScope.launch(ioDispatcher) {
            requestedSession.collectLatest { session ->
                if (session != null) runSession(session)
            }
        }

        keepCpuAwakeWhileStreaming()
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))
        devicesChanged()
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

    private fun restartStreaming() {
        audioEngine.interruptInference()
        audioEngine.approveOutput(0)
        _currentOutput.value = OutputRoute.NONE
        _playbackLevel.value = 0f
        _captionStatus.value = CaptionStatus.Idle
        requestedSession.value = ++sequence
    }

    @SuppressLint("ForegroundServiceType")
    override fun startStreaming() {
        if (_isStreaming.value || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (!requestAudioFocus()) {
            audioEngine.sendError("Could not obtain audio focus. Try listening again.")
            return
        }
        try {
            val notification = notificationHelper.createNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            _isStreaming.value = true
            restartStreaming()
        } catch (e: Exception) {
            abandonAudioFocus()
            HarkLog.e(TAG, "Could not start the microphone service", e)
            audioEngine.sendError("Could not start the microphone service.")
        }
    }

    private suspend fun runSession(session: Long) {
        try {
            audioEngine.sessionMutex.withLock {
                try {
                    audioEngine.allowInference()
                    audioEngine.start()
                    check(audioEngine.isStreaming.value) { "Native stream could not open" }
                    coroutineScope {
                        launch(mainDispatcher) { monitorSession(session) }
                        if (preferences.showTranscription) {
                            val status = prepareWhisper(session)
                            if (status == CaptionStatus.Ready) transcribeSession(session)
                        }
                        awaitCancellation()
                    }
                } finally {
                    audioEngine.approveOutput(0)
                    audioEngine.stop()
                    audioEngine.releaseWhisper()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            HarkLog.e(TAG, "Audio session failed", e)
            withContext(mainDispatcher) {
                if (requestedSession.value == session) {
                    audioEngine.sendError("Listening stopped. Check your audio device and try again.")
                    stopStreaming()
                }
            }
        }
    }

    private suspend fun monitorSession(session: Long) {
        var previousId: Int? = null
        while (requestedSession.value == session) {
            val id = audioEngine.routedOutput()
            if (id == AudioEngine.DISCONNECTED_ROUTE) {
                restartStreaming()
                return
            }
            if (id != previousId) {
                val device = audioEngine.devices.value.outputs.find { it.id == id }
                val route = device?.let { OutputRoute.classify(it.type) } ?: OutputRoute.NONE
                audioEngine.approveOutput(if (route.allowsMonitoring && !preferences.transcriptModeEnabled) id else 0)
                _currentOutput.value = route
                previousId = id
            }
            _audioLevel.value = audioEngine.getTranscriptionLevel()
            _soundHue.value = audioEngine.getSoundHue()
            _playbackLevel.value = audioEngine.playbackLevel()
            delay(50)
        }
    }

    private suspend fun prepareWhisper(session: Long): CaptionStatus {
        val model = whisperModelManager.availableModels.find { it.id == preferences.selectedModelId }
        val status = if (model == null || !whisperModelManager.isModelDownloaded(model)) {
            CaptionStatus.Missing
        } else {
            if (requestedSession.value == session) _captionStatus.value = CaptionStatus.Loading
            if (audioEngine.initWhisper(File(filesDir, model.fileName).absolutePath)) CaptionStatus.Ready else CaptionStatus.Failed
        }
        if (requestedSession.value == session) _captionStatus.value = status
        return status
    }

    override fun saveTranscription() {
        captionRevision++
        history.save { audioEngine.sendError("Could not save captions. Your text is available to retry.") }
        _activeSoundEvents.value = emptyList()
    }

    override fun clearTranscription() {
        captionRevision++
        history.discard()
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

    private suspend fun transcribeSession(session: Long) {
        // Increased buffer to 15 seconds to handle potential processing delays
        val maxBufferSize = 16000 * 15
        val audioBuffer = FloatArray(maxBufferSize)
        var accumulatedSamples = 0

        var revision = captionRevision

        while (currentCoroutineContext().isActive && requestedSession.value == session) {
            if (captionRevision != revision) {
                accumulatedSamples = 0
                revision = captionRevision
            }
            val prefs = preferences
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
                if (currentLevel < prefs.silenceThreshold) {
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
                    threads = prefs.whisperThreads,
                    language = prefs.whisperLanguage,
                    translate = prefs.whisperTranslate
                )
                val duration = System.currentTimeMillis() - startTime

                val isSilence = result.contains("[SILENCE]") || result.contains("[EMPTY]")
                val isNoResult = result.contains("[NO_RESULT]")
                val isError = result.startsWith("ERROR")

                if (!isError && !isSilence && !isNoResult && result.isNotBlank()) {
                    val cleanedResult = result.trim()
                    if (cleanedResult.isNotEmpty()) {
                        withContext(mainDispatcher) {
                            if (requestedSession.value == session && captionRevision == revision) {
                                history.append(cleanedResult)
                                updateSoundEvents(result)
                            }
                        }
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

    override fun stopStreaming() {
        if (!_isStreaming.value) return

        audioEngine.approveOutput(0)
        audioEngine.interruptInference()
        requestedSession.value = null
        _isStreaming.value = false
        saveTranscription()
        _audioLevel.value = 0f
        _playbackLevel.value = 0f
        _captionStatus.value = CaptionStatus.Idle
        abandonAudioFocus()
        stopForeground(STOP_FOREGROUND_REMOVE)
        showAvailableOutput()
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
