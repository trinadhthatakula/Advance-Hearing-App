package com.thivyanstudios.hark.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.thivyanstudios.hark.ui.MainUiState
import com.thivyanstudios.hark.util.Constants
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun StreamAudioControls(
    state: MainUiState,
    onDeviceVolume: (Float) -> Unit,
    onBoost: (Float) -> Unit,
    onExtraLoudness: (Float) -> Unit,
    onBalance: (Float) -> Unit,
    onMicGain: (Float) -> Unit,
    onFocus: (Float) -> Unit,
    onNoiseSuppression: (Float) -> Unit,
    onCompression: (Float) -> Unit,
    onOwnVoice: (Float) -> Unit,
    onReset: () -> Unit,
) {
    SettingsGroup("Audio controls", headerAction = {
        IconButton(onClick = onReset) {
            Icon(Icons.Default.RestartAlt, contentDescription = "Reset audio tuning")
        }
    }) {
        ControlSection("Playback", "Volume, boost, loudness and ear balance", Icons.AutoMirrored.Filled.VolumeUp) {
            AudioSlider("Device volume", state.deviceVolume, onDeviceVolume)
            AudioSlider("Boost", state.boostGainDb, onBoost,
                Constants.Preferences.MIN_BOOST_GAIN..Constants.Preferences.MAX_BOOST_GAIN, decibels(state.boostGainDb))
            AudioSlider("Extra loudness", state.extraLoudness, onExtraLoudness)
            AudioSlider("Ear balance", state.earBalance, onBalance, -1f..1f,
                directionalPercent(state.earBalance, "left", "right", "Center"))
        }
        HorizontalDivider()
        ControlSection("Microphone tuning", "Input sensitivity and listening distance", Icons.Default.Mic) {
            AudioSlider("Input sensitivity", state.micInputGain, onMicGain, -20f..50f, decibels(state.micInputGain))
            AudioSlider("Mic focus", state.proximityFocus, onFocus,
                displayValue = directionalPercent(2f * state.proximityFocus - 1f, "near", "far", "Neutral"))
        }
        HorizontalDivider()
        ControlSection("Voice processing", "Noise suppression, compression and own voice", Icons.Default.GraphicEq) {
            AudioSlider("Noise suppression", state.noiseSuppressionLevel, onNoiseSuppression)
            AudioSlider("Dynamic compression", state.dynamicsLevel, onCompression)
            AudioSlider("Own voice reduction", state.ownVoiceLevel, onOwnVoice)
        }
    }
}

@Composable
private fun ControlSection(
    title: String,
    summary: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SettingsLink(
        title = title,
        detail = summary,
        icon = icon,
        trailing = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
        modifier = Modifier.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        onClick = { expanded = !expanded },
    )
    AnimatedVisibility(visible = expanded) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

@Composable
private fun AudioSlider(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    displayValue: String = "${(value * 100).roundToInt()}%",
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(displayValue, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        val slider = rememberSliderState(value = value, trackRange = range)
        SideEffect { slider.value = value.coerceIn(range) }
        Slider(
            state = slider,
            onValueChange = onChange,
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = displayValue
            },
        )
    }
}

private fun decibels(value: Float): String {
    val db = value.roundToInt()
    return if (db > 0) "+$db dB" else "$db dB"
}

private fun directionalPercent(value: Float, low: String, high: String, midpoint: String): String {
    val percent = (value.coerceIn(-1f, 1f) * 100).roundToInt()
    if (percent == 0) return midpoint
    return "${abs(percent)}% ${if (percent < 0) low else high}"
}
