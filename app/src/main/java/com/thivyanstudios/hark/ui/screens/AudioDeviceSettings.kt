package com.thivyanstudios.hark.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.thivyanstudios.hark.audio.AudioDeviceOption
import com.thivyanstudios.hark.ui.viewmodel.SettingsUiState
import kotlinx.coroutines.launch

@Composable
internal fun AudioDeviceGroup(
    title: String,
    state: SettingsUiState,
    openOverlay: (SettingsOverlay) -> Unit,
) {
    SettingsGroup(title) {
        SettingsLink("Microphone", state.inputDeviceOptions.find { it.id == state.selectedInputDeviceId }?.label
            ?: "Automatic", Icons.Default.Mic) { openOverlay(SettingsOverlay.Microphone) }
        HorizontalDivider()
        SettingsLink("Sound output", state.outputDeviceOptions.find { it.id == state.selectedOutputDeviceId }?.label
            ?: "Automatic", Icons.AutoMirrored.Filled.VolumeUp) { openOverlay(SettingsOverlay.Output) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AudioDeviceSheet(
    microphone: Boolean,
    state: SettingsUiState,
    isStreaming: Boolean,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val title = if (microphone) "Microphone" else "Sound output"
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch {
            sheet.hide()
            if (!sheet.isVisible) onDismiss()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        modifier = Modifier.semantics { paneTitle = title }
    ) {
        Column(Modifier.heightIn(max = LocalWindowInfo.current.containerDpSize.height * 0.8f)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = close) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isStreaming) SettingsHint("Changing the device restarts the active stream.")
                AudioDeviceSettings(microphone, state) { id ->
                    onSelect(id)
                    close()
                }
            }
        }
    }
}

@Composable
private fun AudioDeviceSettings(microphone: Boolean, state: SettingsUiState, onSelect: (Int) -> Unit) {
    val options = if (microphone) state.inputDeviceOptions else state.outputDeviceOptions
    val preference = if (microphone) state.selectedInputDeviceId else state.selectedOutputDeviceId
    val selected = options.find { it.id == preference }?.id ?: AudioDeviceOption.AUTO
    val (system, everyday) = options.partition { it.isSystemInput }
    val selectedSystem = system.any { it.id == selected }
    var expanded by rememberSaveable { mutableStateOf(selectedSystem) }
    LaunchedEffect(selectedSystem) { if (selectedSystem) expanded = true }

    SettingsHint(if (microphone) "Choose what Advance Hearing listens to."
        else "Use wired or Bluetooth earphones for listening. The built-in speaker and earpiece stay muted.")
    val automatic = AudioDeviceOption(AudioDeviceOption.AUTO,
        if (microphone) "Automatic" else "Automatic (follow system)",
        description = when {
            !microphone -> "Follows Android’s current media output as devices connect or disconnect."
            state.useBuiltInMicOnly -> "Prefers a built-in microphone when one is available."
            else -> "Lets Android choose the microphone."
        })
    SettingsGroup(if (microphone) "Preferred input" else "Hear from") {
        DeviceChoices(listOf(automatic) + everyday, selected, state.hapticFeedbackEnabled, onSelect)
    }
    if (system.isNotEmpty()) {
        Surface(shape = SettingsCardShape, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth()) {
                SettingsLink("System inputs", "${system.size} ${if (system.size == 1) "route" else "routes"} supplied by Android",
                    Icons.Default.Tune, trailing = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    modifier = Modifier.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                ) { expanded = !expanded }
                if (expanded) {
                    HorizontalDivider()
                    DeviceChoices(system, selected, state.hapticFeedbackEnabled, onSelect)
                }
            }
        }
    }
    SettingsHint("If a selected device disconnects, Advance Hearing falls back to Automatic.")
}

@Composable
private fun DeviceChoices(options: List<AudioDeviceOption>, selected: Int, haptics: Boolean, onSelect: (Int) -> Unit) {
    val feedback = LocalHapticFeedback.current
    Column(Modifier.selectableGroup()) {
        options.forEachIndexed { index, option ->
            if (index > 0) HorizontalDivider()
            val checked = option.id == selected
            Surface(color = if (checked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent) {
                Row(
                    modifier = Modifier.fillMaxWidth().selectable(checked, role = Role.RadioButton) {
                        if (haptics) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSelect(option.id)
                    }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = checked, onClick = null)
                    SettingsRowText(option.label, option.description)
                }
            }
        }
    }
}
