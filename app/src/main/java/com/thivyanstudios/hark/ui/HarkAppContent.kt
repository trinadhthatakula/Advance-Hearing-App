package com.thivyanstudios.hark.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.thivyanstudios.hark.data.model.SoundScene
import com.thivyanstudios.hark.ui.screens.BottomNavBar
import com.thivyanstudios.hark.ui.screens.HistoryScreen
import com.thivyanstudios.hark.ui.screens.HomeScreen
import com.thivyanstudios.hark.ui.screens.AudioDeviceGroup
import com.thivyanstudios.hark.ui.screens.StreamAudioControls
import com.thivyanstudios.hark.ui.screens.AudioDeviceSheet
import com.thivyanstudios.hark.ui.screens.CaptionSettings
import com.thivyanstudios.hark.ui.screens.LogPrivacyDialog
import com.thivyanstudios.hark.ui.screens.SettingsLayout
import com.thivyanstudios.hark.ui.screens.SettingsOverlay
import com.thivyanstudios.hark.ui.screens.SettingsOverview
import com.thivyanstudios.hark.ui.screens.TranscriptionModels
import com.thivyanstudios.hark.ui.screens.TranscribeScreen
import com.thivyanstudios.hark.ui.theme.HarkToast
import com.thivyanstudios.hark.ui.viewmodel.SettingsViewModel
import com.thivyanstudios.hark.util.Constants.Navigation

private fun pageEnter(direction: Int) =
    fadeIn(tween(260)) + slideInHorizontally(tween(260)) { direction * it / 6 }

private fun pageExit(direction: Int) =
    fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { direction * it / 6 }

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

    var settingsOverlay by rememberSaveable { mutableStateOf<SettingsOverlay?>(null) }
    val showNavigation = currentRoute in Navigation.topLevelRoutes && settingsOverlay == null && takes.isEmpty()
    val forwardDirection = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val density = LocalDensity.current
    var navigationHeight by remember { mutableStateOf(0.dp) }
    val navigationInsets = WindowInsets.navigationBars
    val fabBottomGap = navigationInsets.getBottom(density) + with(density) { 16.dp.roundToPx() }
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            floatingActionButtonPosition = FabPosition.Center,
            floatingActionButton = {
                AnimatedVisibility(
                    visible = showNavigation,
                    enter = fadeIn(tween(260)) + slideInVertically(tween(260)) { it + fabBottomGap },
                    exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it + fabBottomGap },
                    label = "Floating navigation"
                ) {
                    BottomNavBar(
                        modifier = Modifier.onSizeChanged { size ->
                            navigationHeight = with(density) { size.height.toDp() }
                        },
                        currentRoute = currentRoute,
                        onNavigate = { route ->
                            if (showNavigation) navController.navigate(route) {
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
                }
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
            contentWindowInsets = navigationInsets
        ) { innerPadding ->
            // Material 3 positions a centered FAB 16 dp above the bottom system inset.
            val navigationClearance = innerPadding.calculateBottomPadding() + 16.dp + navigationHeight
            NavHost(
                navController = navController,
                startDestination = Navigation.ROUTE_HOME,
                enterTransition = { pageEnter(forwardDirection) },
                exitTransition = { pageExit(-forwardDirection) },
                popEnterTransition = { pageEnter(-forwardDirection) },
                popExitTransition = { pageExit(forwardDirection) },
                predictivePopEnterTransition = { pageEnter(-forwardDirection) },
                predictivePopExitTransition = { pageExit(forwardDirection) },
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(navigationInsets.only(WindowInsetsSides.Horizontal))
                    .consumeWindowInsets(navigationInsets.only(WindowInsetsSides.Bottom))
            ) {
                composable(Navigation.ROUTE_HOME) {
                    val meters by mainViewModel.meters.collectAsStateWithLifecycle()
                    HomeScreen(
                        navigationClearance = navigationClearance,
                        isStreaming = uiState.isStreaming,
                        onStreamButtonClick = onToggleStreaming,
                        boostGainDb = uiState.boostGainDb,
                        onBoostChange = mainViewModel::setBoostGain,
                        selectedScene = SoundScene.matching(
                            uiState.noiseSuppressionLevel, uiState.dynamicsLevel, uiState.ownVoiceLevel, uiState.proximityFocus
                        ),
                        onSceneChange = mainViewModel::setSoundScene,
                        hapticFeedbackEnabled = uiState.hapticFeedbackEnabled,
                        captionStatus = uiState.captionStatus,
                        captionsOnly = uiState.transcriptModeEnabled,
                        currentOutput = uiState.currentOutput,
                        audioLevel = meters.microphone,
                        playbackLevel = meters.playback,
                        soundHue = meters.hue,
                        isRecording = isRecording,
                        onToggleRecording = { mainViewModel.toggleRecording() },
                        onExportRecording = {
                            val recordings = mainViewModel.recordedTakes()
                            when (recordings.size) {
                                0 -> mainViewModel.showMessage("Record audio before exporting.")
                                1 -> mainViewModel.exportRecording(recordings.single())
                                else -> takes = recordings
                            }
                        },
                        devicePicker = {
                            AudioDeviceGroup("Sound routing", settingsState) { settingsOverlay = it }
                        }
                    ) {
                        StreamAudioControls(
                            state = uiState,
                            onDeviceVolume = mainViewModel::setDeviceVolume,
                            onBoost = mainViewModel::setBoostGain,
                            onExtraLoudness = mainViewModel::setExtraLoudness,
                            onBalance = mainViewModel::setEarBalance,
                            onMicGain = mainViewModel::setMicGain,
                            onFocus = mainViewModel::setProximityFocus,
                            onNoiseSuppression = mainViewModel::setNoiseSuppression,
                            onCompression = mainViewModel::setDynamics,
                            onOwnVoice = mainViewModel::setOwnVoice,
                            onReset = mainViewModel::resetAudioControls,
                        )
                    }
                }
                composable(Navigation.ROUTE_TRANSCRIBE) {
                    TranscribeScreen(
                        navigationClearance = navigationClearance,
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
                        navigationClearance = navigationClearance,
                        history = uiState.history,
                        onDeleteAll = { mainViewModel.deleteAllHistory() },
                        onDeleteById = { id -> mainViewModel.deleteHistoryItem(id) },
                        onShare = onShareTranscription
                    )
                }
                composable(Navigation.ROUTE_SETTINGS) {
                    SettingsLayout("Settings", navigationClearance) {
                        SettingsOverview(settingsState, settingsViewModel, openOverlay = { settingsOverlay = it },
                            openModels = { navController.navigate(Navigation.ROUTE_TRANSCRIPTION_MODELS) }) {
                            navController.navigate(Navigation.ROUTE_CAPTION_SETTINGS)
                        }
                    }
                }
                composable(Navigation.ROUTE_CAPTION_SETTINGS) {
                    SettingsLayout("Captions", innerPadding.calculateBottomPadding(), "Settings", { navController.popBackStack() }) {
                        CaptionSettings(settingsState, settingsViewModel) {
                            navController.navigate(Navigation.ROUTE_TRANSCRIPTION_MODELS)
                        }
                    }
                }
                composable(Navigation.ROUTE_TRANSCRIPTION_MODELS) {
                    val parent = if (navController.previousBackStackEntry?.destination?.route == Navigation.ROUTE_CAPTION_SETTINGS) {
                        "Captions"
                    } else "Settings"
                    SettingsLayout("Transcription models", innerPadding.calculateBottomPadding(), parent, { navController.popBackStack() }) {
                        TranscriptionModels(settingsState, settingsViewModel)
                    }
                }
            }
        }

        when (settingsOverlay) {
            SettingsOverlay.Microphone, SettingsOverlay.Output -> {
                val microphone = settingsOverlay == SettingsOverlay.Microphone
                AudioDeviceSheet(
                    microphone = microphone,
                    state = settingsState,
                    isStreaming = uiState.isStreaming,
                    onSelect = if (microphone) settingsViewModel::setInputDeviceId else settingsViewModel::setOutputDeviceId,
                    onDismiss = { settingsOverlay = null },
                )
            }
            SettingsOverlay.Logs -> LogPrivacyDialog({ settingsOverlay = null }, settingsViewModel::generateAndShareLog)
            null -> Unit
        }
    }
}
