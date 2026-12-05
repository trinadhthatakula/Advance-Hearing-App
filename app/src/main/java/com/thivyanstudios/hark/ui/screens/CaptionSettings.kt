package com.thivyanstudios.hark.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.thivyanstudios.hark.R
import com.thivyanstudios.hark.ui.viewmodel.SettingsUiState
import com.thivyanstudios.hark.ui.viewmodel.SettingsViewModel

@Composable
internal fun CaptionSettings(state: SettingsUiState, vm: SettingsViewModel, openModels: () -> Unit) {
    val hasModel = state.downloadedModelIds.isNotEmpty()
    SettingsGroup(if (hasModel) "Transcription" else "Captions") {
        SettingsSwitchRow(stringResource(R.string.settings_show_transcription), Icons.Default.Subtitles,
            state.showTranscription, vm::setShowTranscription, state.hapticFeedbackEnabled)
        HorizontalDivider()
        val selectedModel = state.availableModels.find { it.id == state.selectedModelId && it.id in state.downloadedModelIds }
        SettingsLink("Transcription models", selectedModel?.name ?: "Choose a model",
            Icons.Default.Memory, onClick = openModels)
        if (hasModel) {
            HorizontalDivider()
            SettingsSwitchRow(stringResource(R.string.settings_transcript_mode), Icons.Default.SpeakerNotesOff,
                state.transcriptModeEnabled, vm::setTranscriptModeEnabled, state.hapticFeedbackEnabled)
        }
    }
    if (!hasModel) return
    val haptic = LocalHapticFeedback.current
    val feedback = { if (state.hapticFeedbackEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    SettingsGroup("Appearance and language") {
        var size by remember(state.transcriptionFontSize) { mutableFloatStateOf(state.transcriptionFontSize) }
        SettingsSlider(stringResource(R.string.settings_font_size), "${size.toInt()} sp", size, 14f..48f,
            steps = 17, onChange = { size = it }, onFinish = { vm.setTranscriptionFontSize(size); feedback() })
        HorizontalDivider()
        var menu by remember { mutableStateOf(false) }
        val languages = listOf("en" to "English", "auto" to "Auto-Detect")
        Box {
            SettingsLink("Model language", languages.find { it.first == state.whisperLanguage }?.second ?: "English",
                Icons.Default.Language, trailing = Icons.Default.ArrowDropDown) { menu = true }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                languages.forEach { (code, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { vm.setWhisperLanguage(code); menu = false })
                }
            }
        }
        HorizontalDivider()
        SettingsSwitchRow("Translate to English", Icons.Default.Translate, state.whisperTranslate,
            vm::setWhisperTranslate, state.hapticFeedbackEnabled, enabled = state.whisperLanguage != "en")
    }
    SettingsGroup("Advanced") {
        var silence by remember(state.silenceThreshold) { mutableFloatStateOf(state.silenceThreshold) }
        SettingsSlider(stringResource(R.string.settings_silence_threshold),
            stringResource(R.string.sensitivity_format, (silence * 1000).toInt()), silence, 0.0001f..0.02f,
            onChange = { silence = it }, onFinish = { vm.setSilenceThreshold(silence); feedback() })
        HorizontalDivider()
        SettingsSlider("CPU threads", state.whisperThreads.toString(), state.whisperThreads.toFloat(), 1f..8f,
            steps = 6, onChange = { vm.setWhisperThreads(it.toInt()) }, onFinish = feedback)
    }
}

@Composable
private fun SettingsSlider(
    title: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>,
    steps: Int = 0, onChange: (Float) -> Unit, onFinish: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value, onChange, modifier = Modifier.semantics { contentDescription = title },
            valueRange = range, steps = steps, onValueChangeFinished = onFinish)
    }
}

@Composable
internal fun TranscriptionModels(state: SettingsUiState, vm: SettingsViewModel) {
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    SettingsGroup("Whisper models") {
        state.availableModels.forEachIndexed { index, model ->
            if (index > 0) HorizontalDivider()
            Column(Modifier.padding(horizontal = 14.dp)) {
                if (model.id in state.downloadErrors) {
                    Text("Download failed. Tap Download to retry.", color = MaterialTheme.colorScheme.error)
                }
                WhisperModelItem(model, state.selectedModelId == model.id, model.id in state.downloadedModelIds,
                    state.downloadProgress[model.id], onSelect = { vm.setSelectedModel(model.id) },
                    onDownload = { vm.downloadModel(model.id) }, onDelete = { deleteId = model.id },
                    hapticFeedbackEnabled = state.hapticFeedbackEnabled)
            }
        }
    }
    val model = state.availableModels.find { it.id == deleteId } ?: return
    AlertDialog(
        onDismissRequest = { deleteId = null },
        title = { Text(stringResource(R.string.model_delete_title)) },
        text = { Text(stringResource(R.string.model_delete_message, model.name)) },
        confirmButton = {
            TextButton(onClick = { vm.deleteModel(model.id); deleteId = null }) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.cancel)) } }
    )
}
