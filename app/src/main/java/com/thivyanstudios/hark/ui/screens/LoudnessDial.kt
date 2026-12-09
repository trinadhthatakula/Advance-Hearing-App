package com.thivyanstudios.hark.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.thivyanstudios.hark.R
import com.thivyanstudios.hark.data.model.SoundScene
import com.thivyanstudios.hark.ui.theme.HarkTheme
import com.thivyanstudios.hark.util.Constants.Preferences.MAX_BOOST_GAIN
import com.thivyanstudios.hark.util.Constants.Preferences.MIN_BOOST_GAIN
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val ArcStart = 135f
private const val ArcSweep = 270f

@Composable
internal fun LoudnessDial(
    boostGainDb: Float,
    isStreaming: Boolean,
    haptics: Boolean,
    onBoostChange: (Float) -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentGain by rememberUpdatedState(boostGainDb)
    val changeGain by rememberUpdatedState(onBoostChange)
    var draggingGain by remember { mutableStateOf<Float?>(null) }
    val gain = (draggingGain ?: boostGainDb).coerceIn(MIN_BOOST_GAIN, MAX_BOOST_GAIN)
    val fraction = (gain - MIN_BOOST_GAIN) / (MAX_BOOST_GAIN - MIN_BOOST_GAIN)
    val label = stringResource(R.string.dial_label)
    val value = stringResource(R.string.dial_gain, gain.roundToInt())
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.matchParentSize()
                .semantics {
                    contentDescription = label
                    stateDescription = value
                    progressBarRangeInfo = ProgressBarRangeInfo(gain, MIN_BOOST_GAIN..MAX_BOOST_GAIN,
                        steps = (MAX_BOOST_GAIN - MIN_BOOST_GAIN).toInt() - 1)
                    setProgress {
                        changeGain(it.coerceIn(MIN_BOOST_GAIN, MAX_BOOST_GAIN).roundToInt().toFloat())
                        true
                    }
                }
                .pointerInput(haptics) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val radius = minOf(size.width, size.height) / 2f - 16.dp.toPx()
                        val start = down.position - center
                        if (kotlin.math.abs(start.getDistance() - radius) > 24.dp.toPx()) return@awaitEachGesture
                        // A touch alone must never jump from the current boost to a loud setting.
                        var angle = atan2(start.y, start.x)
                        var db = currentGain.coerceIn(MIN_BOOST_GAIN, MAX_BOOST_GAIN)
                        var lastStep = db.roundToInt()
                        down.consume()
                        try {
                            do {
                                val point = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!point.pressed || point.isConsumed) break
                                val offset = point.position - center
                                val nextAngle = atan2(offset.y, offset.x)
                                val degrees = Math.toDegrees((nextAngle - angle).toDouble()).toFloat()
                                val delta = (degrees + 540f) % 360f - 180f
                                db = (db + delta / ArcSweep * (MAX_BOOST_GAIN - MIN_BOOST_GAIN))
                                    .coerceIn(MIN_BOOST_GAIN, MAX_BOOST_GAIN)
                                angle = nextAngle
                                val step = db.roundToInt()
                                if (step != lastStep) {
                                    if (haptics && step / 3 != lastStep / 3) {
                                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    }
                                    draggingGain = step.toFloat()
                                    changeGain(step.toFloat())
                                    lastStep = step
                                }
                                point.consume()
                            } while (true)
                        } finally {
                            draggingGain = null
                        }
                    }
                }
        ) {
            val radius = minOf(size.width, size.height) / 2f - 16.dp.toPx()
            val bounds = Size(radius * 2, radius * 2)
            val origin = Offset(center.x - radius, center.y - radius)
            val stroke = Stroke(12.dp.toPx(), cap = StrokeCap.Round)
            drawArc(colors.outlineVariant, ArcStart, ArcSweep, false, origin, bounds, style = stroke)
            drawArc(colors.primary, ArcStart, ArcSweep * fraction, false, origin, bounds, style = stroke)
            val radians = Math.toRadians((ArcStart + ArcSweep * fraction).toDouble())
            val thumb = center + Offset(cos(radians).toFloat(), sin(radians).toFloat()) * radius
            drawCircle(colors.primary, 10.dp.toPx(), thumb)
            drawCircle(colors.onPrimary, 3.dp.toPx(), thumb)
        }

        Surface(
            onClick = {
                if (haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggle()
            },
            modifier = Modifier.fillMaxSize(0.60f),
            shape = CircleShape,
            color = if (isStreaming) colors.primary else colors.primaryContainer,
        ) {
            Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(if (isStreaming) Icons.Filled.Stop else Icons.Filled.Mic, null, Modifier.size(36.dp))
                Text(stringResource(if (isStreaming) R.string.dial_stop else R.string.dial_listen),
                    style = MaterialTheme.typography.labelLarge)
            }
        }
        Text(value, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).clearAndSetSemantics {},
            style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun SoundScenePicker(selected: SoundScene?, haptics: Boolean, onSelect: (SoundScene) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(if (selected == null) R.string.custom_scene else R.string.sound_scene),
            style = MaterialTheme.typography.labelLarge, modifier = Modifier.semantics { heading() })
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SoundScene.entries.forEach { scene ->
                val active = scene == selected
                val colors = MaterialTheme.colorScheme
                Box(
                    modifier = Modifier.clip(MaterialTheme.shapes.medium)
                        .background(if (active) colors.primary else colors.surfaceVariant)
                        .selectable(selected = active, role = Role.RadioButton) {
                            if (haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSelect(scene)
                        }
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(scene.label), style = MaterialTheme.typography.labelLarge,
                        color = if (active) colors.onPrimary else colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ListeningControlsPreview() {
    HarkTheme {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LoudnessDial(12f, false, false, {}, {}, Modifier.size(204.dp))
            SoundScenePicker(SoundScene.Talk, false) {}
        }
    }
}
