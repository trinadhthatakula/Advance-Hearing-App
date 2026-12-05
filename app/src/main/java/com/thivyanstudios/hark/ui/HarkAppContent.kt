package com.thivyanstudios.hark.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.thivyanstudios.hark.ui.screens.BottomNavBar
import com.thivyanstudios.hark.ui.screens.HistoryScreen
import com.thivyanstudios.hark.ui.screens.HomeScreen
import com.thivyanstudios.hark.ui.screens.SettingsScreen
import com.thivyanstudios.hark.ui.screens.TranscribeScreen
import com.thivyanstudios.hark.ui.theme.HarkToast
import com.thivyanstudios.hark.ui.viewmodel.SettingsViewModel
import com.thivyanstudios.hark.util.Constants.Navigation

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HarkAppContent(
    uiState: MainUiState,
    snackbarHostState: SnackbarHostState,
    mainViewModel: com.thivyanstudios.hark.ui.viewmodel.MainViewModel,
    settingsViewModel: SettingsViewModel,
    onToggleStreaming: () -> Unit,
    onClearTranscription: () -> Unit,
    onShareTranscription: (String) -> Unit,
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Navigation.ROUTE_HOME
    
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val isRecording by mainViewModel.isRecording.collectAsStateWithLifecycle()
    var takes by remember { mutableStateOf(emptyList<java.io.File>()) }
    if (takes.isNotEmpty()) {
        AlertDialog(onDismissRequest = { takes = emptyList() }, title = { Text("Export recording") },
            text = {
                LazyColumn { items(takes) { dir ->
                    TextButton(onClick = { mainViewModel.exportRecording(dir); takes = emptyList() }) {
                        Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(dir.lastModified())))
                    }
                } }
            },
            confirmButton = {}, dismissButton = { TextButton(onClick = { takes = emptyList() }) { Text("Close") } })
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                BottomNavBar(
                    currentRoute = currentRoute,
                    onNavigate = { route ->
                        navController.navigate(route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    hapticFeedbackEnabled = uiState.hapticFeedbackEnabled,
                    showCaptions = uiState.showTranscription || uiState.transcription.isNotBlank()
                )
            },
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState
                ) { data ->
                    HarkToast(
                        snackbarData = data,
                        icon = Icons.Default.Info
                    )
                }
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Navigation.ROUTE_HOME,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                composable(Navigation.ROUTE_HOME) {
                    val meters by mainViewModel.meters.collectAsStateWithLifecycle()
                    HomeScreen(
                        isStreaming = uiState.isStreaming,
                        onStreamButtonClick = onToggleStreaming,
                        hapticFeedbackEnabled = uiState.hapticFeedbackEnabled,
                        captionStatus = uiState.captionStatus,
                        captionsOnly = uiState.transcriptModeEnabled,
                        currentOutput = uiState.currentOutput,
                        audioLevel = meters.microphone,
                        playbackLevel = meters.playback,
                        soundHue = meters.hue,
                        boostGainDb = uiState.boostGainDb,
                        micInputGain = uiState.micInputGain,
                        earBalance = uiState.earBalance,
                        noiseSuppressionLevel = uiState.noiseSuppressionLevel,
                        dynamicsLevel = uiState.dynamicsLevel,
                        ownVoiceLevel = uiState.ownVoiceLevel,
                        extraLoudness = uiState.extraLoudness,
                        deviceVolume = uiState.deviceVolume,
                        proximityFocus = uiState.proximityFocus,
                        inputDeviceOptions = uiState.inputDeviceOptions,
                        outputDeviceOptions = uiState.outputDeviceOptions,
                        selectedInputDeviceId = uiState.selectedInputDeviceId,
                        selectedOutputDeviceId = uiState.selectedOutputDeviceId,
                        onSelectInputDevice = { mainViewModel.setInputDevice(it) },
                        onSelectOutputDevice = { mainViewModel.setOutputDevice(it) },
                        onBoostChange = { mainViewModel.setBoostGain(it) },
                        onEarBalanceChange = { mainViewModel.setEarBalance(it) },
                        onNoiseSuppressionChange = { mainViewModel.setNoiseSuppression(it) },
                        onDynamicsChange = { mainViewModel.setDynamics(it) },
                        onOwnVoiceChange = { mainViewModel.setOwnVoice(it) },
                        onExtraLoudnessChange = { mainViewModel.setExtraLoudness(it) },
                        onProximityChange = { mainViewModel.setProximityFocus(it) },
                        onDeviceVolumeChange = { mainViewModel.setDeviceVolume(it) },
                        onMicGainChange = { mainViewModel.setMicGain(it) },
                        onResetControls = { mainViewModel.resetAudioControls() },
                        isRecording = isRecording,
                        onToggleRecording = { mainViewModel.toggleRecording() },
                        onExportRecording = {
                            val recordings = mainViewModel.recordedTakes()
                            when (recordings.size) {
                                0 -> mainViewModel.showMessage("Record audio before exporting.")
                                1 -> mainViewModel.exportRecording(recordings.single())
                                else -> takes = recordings
                            }
                        }
                    )
                }
                composable(Navigation.ROUTE_TRANSCRIBE) {
                    TranscribeScreen(
                        isStreaming = uiState.isStreaming,
                        transcription = uiState.transcription,
                        activeSoundEvents = uiState.activeSoundEvents,
                        captionStatus = uiState.captionStatus,
                        onSave = { mainViewModel.saveTranscription() },
                        onClearTranscription = onClearTranscription,
                        onShareTranscription = onShareTranscription,
                        fontSize = settingsState.transcriptionFontSize
                    )
                }
                composable(Navigation.ROUTE_HISTORY) {
                    HistoryScreen(
                        history = uiState.history,
                        onDeleteAll = { mainViewModel.deleteAllHistory() },
                        onDeleteById = { id -> mainViewModel.deleteHistoryItem(id) },
                        onShare = onShareTranscription
                    )
                }
                composable(Navigation.ROUTE_SETTINGS) {
                    SettingsScreen(
                        settingsViewModel = settingsViewModel
                    )
                }
            }
        }

    }
}
