package com.thivyanstudios.hark.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.thivyanstudios.hark.R
import com.thivyanstudios.hark.ui.viewmodel.SettingsUiState
import com.thivyanstudios.hark.ui.viewmodel.SettingsViewModel

internal enum class SettingsOverlay { Microphone, Output, Logs }

@Composable
internal fun SettingsLayout(
    title: String,
    bottomClearance: Dp,
    parentTitle: String? = null,
    onBack: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .semantics { paneTitle = title }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (parentTitle != null) {
            TextButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(parentTitle)
            }
        } else {
            Spacer(Modifier.height(4.dp))
        }
        Text(title, modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        content()
        Spacer(Modifier.height(bottomClearance + 12.dp))
    }
}

@Composable
internal fun SettingsOverview(
    state: SettingsUiState,
    vm: SettingsViewModel,
    openOverlay: (SettingsOverlay) -> Unit,
    openModels: () -> Unit,
    openCaptions: () -> Unit,
) {
    AudioDeviceGroup("Audio devices", state, openOverlay)
    SettingsGroup("Experience") {
        SettingsSwitchRow(stringResource(R.string.settings_haptic_feedback), Icons.Default.Vibration,
            state.hapticFeedbackEnabled, vm::setHapticFeedbackEnabled, state.hapticFeedbackEnabled)
        HorizontalDivider()
        SettingsSwitchRow(stringResource(R.string.settings_keep_screen_on), Icons.Default.Lightbulb,
            state.keepScreenOn, vm::setKeepScreenOn, state.hapticFeedbackEnabled)
        HorizontalDivider()
        SettingsSwitchRow(stringResource(R.string.settings_allow_background), Icons.Default.PlayCircle,
            state.allowBackground, vm::setAllowBackground, state.hapticFeedbackEnabled)
    }
    SettingsGroup("Connectivity") {
        SettingsSwitchRow(stringResource(R.string.settings_disable_hearing_aid_priority),
            Icons.Default.Hearing, state.disableHearingAidPriority,
            vm::setDisableHearingAidPriority, state.hapticFeedbackEnabled)
        HorizontalDivider()
        SettingsSwitchRow(stringResource(R.string.settings_bypass_bluetooth_checks),
            Icons.Default.Bluetooth, state.bypassBluetoothChecks, vm::setBypassBluetoothChecks,
            state.hapticFeedbackEnabled, enabled = state.isDeveloperOptionsEnabled)
        if (!state.isDeveloperOptionsEnabled) {
            SettingsHint("Enable Android developer options to change Bluetooth checks.", Modifier.padding(12.dp))
        }
    }
    val hasCaptionModel = state.downloadedModelIds.isNotEmpty()
    if (!hasCaptionModel) CaptionSettings(state, vm, openModels)
    SettingsGroup(if (hasCaptionModel) "More settings" else "Support") {
        if (hasCaptionModel) {
            SettingsLink("Captions", "Models, language and appearance", Icons.Default.Subtitles, onClick = openCaptions)
            HorizontalDivider()
        }
        SettingsLink(stringResource(R.string.settings_generate_log), "Review what gets shared", Icons.Default.BugReport) {
            openOverlay(SettingsOverlay.Logs)
        }
    }
    SettingsHint(state.versionName)
}

@Composable
internal fun LogPrivacyDialog(onDismiss: () -> Unit, generateLog: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.privacy_policy_title)) },
        text = { Text(stringResource(R.string.privacy_policy_content)) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); generateLog() }) { Text(stringResource(R.string.accept)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
