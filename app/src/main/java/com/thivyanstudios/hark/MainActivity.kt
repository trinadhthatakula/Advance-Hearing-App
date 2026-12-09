package com.thivyanstudios.hark

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thivyanstudios.hark.service.AudioServiceManager
import com.thivyanstudios.hark.ui.MicrophonePermissionDialog
import com.thivyanstudios.hark.ui.HarkAppContent
import com.thivyanstudios.hark.ui.theme.HarkTheme
import com.thivyanstudios.hark.ui.viewmodel.MainViewModel
import com.thivyanstudios.hark.ui.viewmodel.SettingsViewModel
import com.thivyanstudios.hark.util.HarkLog
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.net.toUri
import androidx.core.content.edit
import android.provider.Settings
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var audioServiceManager: AudioServiceManager
    private val mainViewModel: MainViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onStart() {
        super.onStart()
        HarkLog.i("MainActivity", "onStart")
        audioServiceManager.bindService()
    }

    override fun onStop() {
        super.onStop()
        HarkLog.i("MainActivity", "onStop")
        audioServiceManager.unbindService()
    }

    override fun onDestroy() {
        super.onDestroy()
        HarkLog.i("MainActivity", "onDestroy")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        HarkLog.i("MainActivity", "onCreate")
        
        // Keep splash screen until the app is ready to draw
        splashScreen.setKeepOnScreenCondition {
             mainViewModel.uiState.value.isLoading
        }
        
        enableEdgeToEdge()

        setContent {
            val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }

            var showMicrophoneDialog by rememberSaveable { mutableStateOf(false) }
            val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) startListening() else showMicrophoneDialog = true
            }

            LaunchedEffect(true) {
                mainViewModel.snackbarEvents.collect { message ->
                    // Only show snackbar if there isn't one already showing
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
                }
            }

            // Handle Screen On/Off Flag
            LaunchedEffect(uiState.keepScreenOn) {
                if (uiState.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            HarkTheme {
                HarkAppContent(
                    uiState = uiState,
                    snackbarHostState = snackbarHostState,
                    mainViewModel = mainViewModel,
                    settingsViewModel = settingsViewModel,
                    onToggleStreaming = {
                        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            startListening()
                        } else {
                            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onClearTranscription = { mainViewModel.clearTranscription() },
                    onShareTranscription = { text -> shareTranscription(text) }
                )
                if (showMicrophoneDialog) {
                    MicrophonePermissionDialog(
                        onDismiss = { showMicrophoneDialog = false },
                        onOpenSettings = {
                            showMicrophoneDialog = false
                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
                        }
                    )
                }
            }
        }

        audioServiceManager.startService()
    }

    private fun shareTranscription(text: String) {
        val sendIntent: Intent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, text)
            type = "text/plain"
        }

        val shareIntent = Intent.createChooser(sendIntent, getString(R.string.share_transcription_title))
        startActivity(shareIntent)
    }

    @SuppressLint("MissingPermission")
    private fun startListening() {
        mainViewModel.toggleStreaming(getString(R.string.connect_hearing_system_first))
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            val prefs = getPreferences(MODE_PRIVATE)
            if (!prefs.getBoolean("asked_notification", false)) {
                prefs.edit { putBoolean("asked_notification", true) }
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
