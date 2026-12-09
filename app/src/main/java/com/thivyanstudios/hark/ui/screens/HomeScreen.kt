package com.thivyanstudios.hark.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.thivyanstudios.hark.data.model.SoundScene
import com.thivyanstudios.hark.R
import com.thivyanstudios.hark.audio.model.LatencyClass
import com.thivyanstudios.hark.audio.model.OutputRoute
import com.thivyanstudios.hark.ui.theme.HarkText
import com.thivyanstudios.hark.service.CaptionStatus

@Composable
fun HomeScreen(
    isStreaming: Boolean,
    onStreamButtonClick: () -> Unit,
    boostGainDb: Float,
    onBoostChange: (Float) -> Unit,
    selectedScene: SoundScene?,
    onSceneChange: (SoundScene) -> Unit,
    hapticFeedbackEnabled: Boolean,
    captionStatus: CaptionStatus,
    captionsOnly: Boolean,
    playbackLevel: Float,
    currentOutput: OutputRoute = OutputRoute.NONE,
    audioLevel: Float = 0f,
    soundHue: Float = 0f,
    isRecording: Boolean = false,
    onToggleRecording: () -> Unit = {},
    onExportRecording: () -> Unit = {},
    navigationClearance: Dp = 0.dp,
    devicePicker: @Composable () -> Unit,
    tuningControls: @Composable () -> Unit,
) {
    val scrollState = rememberScrollState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.safeDrawing))
            Spacer(Modifier.height(16.dp))

            // Status
            HarkText(
                text = if (isStreaming) "STREAMING" else "READY",
                style = MaterialTheme.typography.labelLarge.copy(
                    letterSpacing = 4.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isStreaming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
            if (isStreaming || currentOutput.isConnected) {
                Spacer(Modifier.height(8.dp))
                OutputRouteBadge(currentOutput, isStreaming, captionsOnly)
            }

            Spacer(Modifier.height(12.dp))
            LoudnessDial(
                boostGainDb = boostGainDb,
                isStreaming = isStreaming,
                haptics = hapticFeedbackEnabled,
                onBoostChange = onBoostChange,
                onToggle = onStreamButtonClick,
                modifier = Modifier.size(204.dp),
            )
            Text(
                stringResource(R.string.dial_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (isStreaming && captionStatus != CaptionStatus.Idle) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(captionStatus.description(), color = MaterialTheme.colorScheme.onSurface)
            }

            // The playback meter uses the samples that pass the native route check.
            if (isStreaming) {
                Spacer(modifier = Modifier.height(20.dp))
                // Optional: colour the waveform by the sound's character (ZCR hue) so the
                // same sound stays the same colour and noise vs music/voice look different.
                var colorBySound by remember { mutableStateOf(false) }
                // hue: tonal (music/voice, low ZCR) -> green/cyan; broadband noise -> red.
                val soundColor = Color.hsv(((1f - soundHue.coerceIn(0f, 1f)) * 150f), 0.85f, 0.95f)
                HarkText(
                    text = if (colorBySound) "🎨 Colour by sound: ON" else "🎨 Colour by sound: OFF",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (colorBySound) soundColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clickable { colorBySound = !colorBySound }
                        .padding(vertical = 4.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                HarkText(
                    text = "🎙 Mic input",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                WaveMeter(
                    level = audioLevel,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    barColor = if (colorBySound) soundColor else Color(0xFF4CAF50)
                )
                Spacer(modifier = Modifier.height(10.dp))
                HarkText(
                    text = "Playback level",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                WaveMeter(
                    level = playbackLevel,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    barColor = if (colorBySound) soundColor else Color(0xFF2196F3)
                )
            }

            Spacer(Modifier.height(16.dp))
            devicePicker()
            Spacer(Modifier.height(12.dp))
            SoundScenePicker(selectedScene, hapticFeedbackEnabled, onSceneChange)

            // Diagnostic recording: capture raw mic + processed output to WAV, then export.
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    onClick = onToggleRecording,
                    enabled = isStreaming,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isRecording) Color(0xFFF44336).copy(alpha = 0.9f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isStreaming) 0.7f else 0.3f)
                ) {
                    HarkText(
                        text = if (isRecording) "⏹ Stop rec" else "⏺ Record",
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (isRecording) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                    )
                }
                Surface(
                    onClick = onExportRecording,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
                ) {
                    HarkText(
                        text = "📤 Export",
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            tuningControls()

            Spacer(modifier = Modifier.height(navigationClearance + 24.dp))
        }
    }
}

/**
 * A scrolling RMS waveform/bar-meter of the mic level. Continuous bars = audio flowing;
 * a flat line means the mic isn't being captured. Frame-paced (no recomposition storm).
 */
@Composable
private fun WaveMeter(level: Float, modifier: Modifier = Modifier, barColor: Color = Color(0xFF4CAF50)) {
    val barCount = 64
    val history = remember { FloatArray(barCount) }
    val head = remember { intArrayOf(0) }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { tick = it } }
    Canvas(modifier) {
        tick // read so the draw re-runs each frame
        // sample the current level into the ring
        history[head[0]] = level.coerceIn(0f, 1f)
        head[0] = (head[0] + 1) % barCount
        val bw = size.width / barCount
        val mid = size.height / 2f
        for (i in 0 until barCount) {
            val raw = history[(head[0] + i) % barCount]
            // Perceptual scaling: sqrt + gain so quiet/distant sources are clearly visible
            // (a -42 dBFS signal is tiny on a linear scale).
            val v = kotlin.math.sqrt((raw * 6f).coerceIn(0f, 1f))
            val h = (v * size.height).coerceAtLeast(2f)
            drawRect(
                color = barColor.copy(alpha = 0.4f + 0.6f * v),
                topLeft = Offset(i * bw + bw * 0.15f, mid - h / 2f),
                size = Size(bw * 0.7f, h)
            )
        }
    }
}

/**
 * Shows the active output device, its approximate round-trip latency, and a colour-coded
 * dot indicating how "live" the path is. Classic Bluetooth (A2DP) is flagged as laggy,
 * since 150–300 ms makes real-time monitoring unusable (see docs/research/05).
 */
@Composable
private fun OutputRouteBadge(route: OutputRoute, streaming: Boolean, captionsOnly: Boolean) {
    if (!streaming || captionsOnly || !route.allowsMonitoring) {
        Text(
            when {
                !streaming -> "Available output · ${route.label}"
                captionsOnly -> "Capture active · output muted in captions-only mode"
                else -> "Output muted · connect earphones"
            },
            color = MaterialTheme.colorScheme.onSurface
        )
        return
    }
    val dotColor = when (route.latencyClass) {
        LatencyClass.LIVE -> Color(0xFF4CAF50)      // green
        LatencyClass.MARGINAL -> Color(0xFFFFB300)  // amber
        LatencyClass.LAGGY -> Color(0xFFF44336)     // red
        LatencyClass.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusWord = when (route.latencyClass) {
        LatencyClass.LIVE -> "Live"
        LatencyClass.MARGINAL -> "Slight lag"
        LatencyClass.LAGGY -> "Laggy"
        LatencyClass.NONE -> ""
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier
                .background(
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    RoundedCornerShape(20.dp)
                )
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(dotColor, CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${route.label}  •  ${route.approxLatencyMs}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
            )
        }
        if (route.latencyClass == LatencyClass.LAGGY) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Bluetooth (A2DP) adds noticeable delay — use wired/USB for true live audio.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        } else if (statusWord.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = statusWord,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
