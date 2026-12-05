package com.thivyanstudios.hark.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thivyanstudios.hark.R
import com.thivyanstudios.hark.audio.model.LatencyClass
import com.thivyanstudios.hark.audio.model.OutputRoute
import com.thivyanstudios.hark.ui.theme.HarkText
import com.thivyanstudios.hark.ui.theme.SquishyBox
import com.thivyanstudios.hark.util.Constants
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    isStreaming: Boolean,
    onStreamButtonClick: () -> Unit,
    hapticFeedbackEnabled: Boolean,
    isModelAvailable: Boolean,
    currentOutput: OutputRoute = OutputRoute.NONE,
    audioLevel: Float = 0f,
    soundHue: Float = 0f,
    boostGainDb: Float = 0f,
    micInputGain: Float = 0f,
    earBalance: Float = 0f,
    noiseSuppressionLevel: Float = 0f,
    dynamicsLevel: Float = 0f,
    ownVoiceLevel: Float = 0f,
    extraLoudness: Float = 0f,
    deviceVolume: Float = 0f,
    proximityFocus: Float = 0.5f,
    inputDeviceOptions: List<com.thivyanstudios.hark.audio.AudioDeviceOption> = emptyList(),
    outputDeviceOptions: List<com.thivyanstudios.hark.audio.AudioDeviceOption> = emptyList(),
    selectedInputDeviceId: Int = -1,
    selectedOutputDeviceId: Int = -1,
    onSelectInputDevice: (Int) -> Unit = {},
    onSelectOutputDevice: (Int) -> Unit = {},
    onBoostChange: (Float) -> Unit = {},
    onEarBalanceChange: (Float) -> Unit = {},
    onNoiseSuppressionChange: (Float) -> Unit = {},
    onDynamicsChange: (Float) -> Unit = {},
    onOwnVoiceChange: (Float) -> Unit = {},
    onExtraLoudnessChange: (Float) -> Unit = {},
    onProximityChange: (Float) -> Unit = {},
    onDeviceVolumeChange: (Float) -> Unit = {},
    onMicGainChange: (Float) -> Unit = {},
    onResetControls: () -> Unit = {},
    isRecording: Boolean = false,
    onToggleRecording: () -> Unit = {},
    onExportRecording: () -> Unit = {}
) {
    var isButtonEnabled by remember { mutableStateOf(true) }
    
    val infiniteTransition = rememberInfiniteTransition(label = "PulseTransition")
    
    // Base pulse animation
    val basePulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ), label = "BasePulseScale"
    )
    
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ), label = "PulseAlpha"
    )

    val buttonColor by animateColorAsState(
        targetValue = if (isStreaming) Color(0xFF4CAF50) else Color(0xFFF44336),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "ButtonColor"
    )

    LaunchedEffect(isStreaming) {
        isButtonEnabled = true
    }

    LaunchedEffect(isButtonEnabled) {
        if (!isButtonEnabled) {
            delay(5000L)
            isButtonEnabled = true
        }
    }

    val scrollState = rememberScrollState()
    val navigationBarsPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var controlsExpanded by remember { mutableStateOf(false) }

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
            Spacer(modifier = Modifier.height(72.dp))

            // Status
            HarkText(
                text = if (isStreaming) "STREAMING" else "READY",
                style = MaterialTheme.typography.labelLarge.copy(
                    letterSpacing = 4.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isStreaming) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            HarkText(
                text = if (isStreaming) "Tap to stop" else "Tap the mic to start",
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            )
            if (currentOutput.isConnected) {
                Spacer(modifier = Modifier.height(16.dp))
                OutputRouteBadge(route = currentOutput)
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Mic button + pulsing rings
            Box(contentAlignment = Alignment.Center) {
                if (isStreaming) {
                    repeat(3) { index ->
                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .graphicsLayer {
                                    val finalScale = basePulseScale + (index * 0.15f)
                                    scaleX = finalScale
                                    scaleY = finalScale
                                    alpha = pulseAlpha / (index + 1)
                                }
                                .background(buttonColor.copy(alpha = 0.4f), CircleShape)
                                .border(1.dp, buttonColor, CircleShape)
                        )
                    }
                }
                SquishyBox(
                    onClick = {
                        if (isButtonEnabled) {
                            isButtonEnabled = false
                            onStreamButtonClick()
                        }
                    },
                    modifier = Modifier.size(140.dp),
                    backgroundColor = buttonColor,
                    enabled = isButtonEnabled,
                    hapticFeedbackEnabled = hapticFeedbackEnabled
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Image(
                            painter = if (isStreaming) painterResource(id = R.drawable.ic_mic_on)
                                      else painterResource(id = R.drawable.ic_mic_off),
                            contentDescription = stringResource(R.string.cd_stream_button),
                            modifier = Modifier.size(72.dp)
                        )
                    }
                }
            }

            // Activity chip
            if (isStreaming && isModelAvailable) {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(6.dp).background(Color(0xFF4CAF50), CircleShape))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Whisper is running",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }

            // Two live waveforms: raw mic IN, and what's sent to the speaker OUT
            // (input level scaled by the current Boost + Mic + Extra-loudness gain).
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
                // Output = mic-level (already includes mic gain) × Boost + Extra loudness.
                val gainFactor = Math.pow(
                    10.0,
                    ((boostGainDb + extraLoudness * 6f) / 20.0)
                ).toFloat()
                val outLevel = (audioLevel * gainFactor).coerceIn(0f, 1f)
                HarkText(
                    text = "🔊 To speaker",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                WaveMeter(
                    level = outLevel,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    barColor = if (colorBySound) soundColor else Color(0xFF2196F3)
                )
            }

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

            Spacer(modifier = Modifier.height(28.dp))

            // Sound routing: pick the mic (input) and the speaker (output) independently. Putting
            // them on different devices (mic on a BT earbud, sound to the phone speaker, etc.)
            // is what stops feedback howling.
            DeviceRoutingCard(
                inputDeviceOptions = inputDeviceOptions,
                outputDeviceOptions = outputDeviceOptions,
                selectedInputDeviceId = selectedInputDeviceId,
                selectedOutputDeviceId = selectedOutputDeviceId,
                onSelectInputDevice = onSelectInputDevice,
                onSelectOutputDevice = onSelectOutputDevice
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Collapsible "Audio controls" card — hidden by default, tap to expand.
            Surface(
                onClick = { controlsExpanded = !controlsExpanded },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                tonalElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HarkText(
                        text = "🎛  Audio controls",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    Text(
                        text = if (controlsExpanded) "Hide  ▾" else "Adjust  ▸",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            AnimatedVisibility(visible = controlsExpanded) {
                Column(modifier = Modifier.padding(top = 16.dp)) {
                    BoostControls(
                        boostGainDb = boostGainDb,
                        micInputGain = micInputGain,
                        earBalance = earBalance,
                        noiseSuppressionLevel = noiseSuppressionLevel,
                        dynamicsLevel = dynamicsLevel,
                        ownVoiceLevel = ownVoiceLevel,
                        extraLoudness = extraLoudness,
                        deviceVolume = deviceVolume,
                        proximityFocus = proximityFocus,
                        onBoostChange = onBoostChange,
                        onMicGainChange = onMicGainChange,
                        onEarBalanceChange = onEarBalanceChange,
                        onNoiseSuppressionChange = onNoiseSuppressionChange,
                        onDynamicsChange = onDynamicsChange,
                        onOwnVoiceChange = onOwnVoiceChange,
                        onExtraLoudnessChange = onExtraLoudnessChange,
                        onProximityChange = onProximityChange,
                        onDeviceVolumeChange = onDeviceVolumeChange,
                        onResetControls = onResetControls
                    )
                }
            }

            // Clear the floating bottom navigation bar.
            Spacer(modifier = Modifier.height(140.dp + navigationBarsPadding))
        }
    }
}

/**
 * Collapsible card to choose the microphone (input) and the sound output independently,
 * each from the list of currently-connected devices. Expanded by default so it's discoverable.
 */
@Composable
private fun DeviceRoutingCard(
    inputDeviceOptions: List<com.thivyanstudios.hark.audio.AudioDeviceOption>,
    outputDeviceOptions: List<com.thivyanstudios.hark.audio.AudioDeviceOption>,
    selectedInputDeviceId: Int,
    selectedOutputDeviceId: Int,
    onSelectInputDevice: (Int) -> Unit,
    onSelectOutputDevice: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(true) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        tonalElevation = 2.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HarkText(
                    text = "🔀  Sound routing",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface
                    )
                )
                Text(
                    text = if (expanded) "Hide  ▾" else "Show  ▸",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    HarkText(
                        text = "🎤 Microphone (listen with)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    DeviceChips(
                        options = inputDeviceOptions,
                        selectedId = selectedInputDeviceId,
                        onSelect = onSelectInputDevice
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    HarkText(
                        text = "🔊 Output (hear from)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    DeviceChips(
                        options = outputDeviceOptions,
                        selectedId = selectedOutputDeviceId,
                        onSelect = onSelectOutputDevice
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    HarkText(
                        text = "Tip: keep mic and output on DIFFERENT devices to avoid howling. " +
                               "Changing a device restarts the stream.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** A horizontally-scrolling row of selectable chips: "Auto" first, then each connected device. */
@Composable
private fun DeviceChips(
    options: List<com.thivyanstudios.hark.audio.AudioDeviceOption>,
    selectedId: Int,
    onSelect: (Int) -> Unit
) {
    val auto = com.thivyanstudios.hark.audio.AudioDeviceOption(
        com.thivyanstudios.hark.audio.AudioDeviceOption.AUTO, "Auto"
    )
    val rows = listOf(auto) + options
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rows.forEach { opt ->
            val selected = opt.id == selectedId ||
                (opt.id == com.thivyanstudios.hark.audio.AudioDeviceOption.AUTO && selectedId <= 0)
            FilterChip(
                selected = selected,
                onClick = { onSelect(opt.id) },
                label = { Text(opt.label, maxLines = 1) }
            )
        }
    }
    if (options.isEmpty()) {
        HarkText(
            text = "No extra devices connected — using the phone.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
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
private fun OutputRouteBadge(route: OutputRoute) {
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
                color = Color(0xFFF44336).copy(alpha = 0.9f),
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        } else if (statusWord.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = statusWord,
                style = MaterialTheme.typography.labelSmall,
                color = dotColor.copy(alpha = 0.9f)
            )
        }
    }
}

/**
 * Live audio controls under the mic: a "Boost" (max-volume) slider and a Left–Right
 * ear-balance slider. Both update immediately via DataStore -> service -> native engine.
 */
@Composable
private fun BoostControls(
    boostGainDb: Float,
    micInputGain: Float,
    earBalance: Float,
    noiseSuppressionLevel: Float,
    dynamicsLevel: Float,
    ownVoiceLevel: Float,
    extraLoudness: Float,
    deviceVolume: Float,
    proximityFocus: Float,
    onBoostChange: (Float) -> Unit,
    onMicGainChange: (Float) -> Unit,
    onEarBalanceChange: (Float) -> Unit,
    onNoiseSuppressionChange: (Float) -> Unit,
    onDynamicsChange: (Float) -> Unit,
    onOwnVoiceChange: (Float) -> Unit,
    onExtraLoudnessChange: (Float) -> Unit,
    onProximityChange: (Float) -> Unit,
    onDeviceVolumeChange: (Float) -> Unit,
    onResetControls: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Device (phone) volume — drives the system media volume. Local state keeps the
        // drag smooth; re-seeds when the upstream value changes (e.g. hardware buttons).
        var deviceVol by remember(deviceVolume) { mutableFloatStateOf(deviceVolume) }
        LabeledPercentSlider(
            label = "🔉 Device volume",
            value = deviceVol,
            onValueChange = { deviceVol = it; onDeviceVolumeChange(it) }
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HarkText(
                text = "🔊 Boost",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            )
            HarkText(
                text = "+${boostGainDb.roundToInt()} dB",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            )
        }
        Slider(
            value = boostGainDb.coerceIn(
                Constants.Preferences.MIN_BOOST_GAIN,
                Constants.Preferences.MAX_BOOST_GAIN
            ),
            onValueChange = onBoostChange,
            valueRange = Constants.Preferences.MIN_BOOST_GAIN..Constants.Preferences.MAX_BOOST_GAIN
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Microphone input sensitivity (dB).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HarkText(
                text = "🎤 Microphone",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            )
            HarkText(
                text = "${if (micInputGain >= 0f) "+" else ""}${micInputGain.roundToInt()} dB",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            )
        }
        Slider(
            value = micInputGain.coerceIn(-20f, 50f),
            onValueChange = onMicGainChange,
            valueRange = -20f..50f
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "◀ Left",
                style = MaterialTheme.typography.labelMedium,
                color = if (earBalance < -0.02f) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Ear balance",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Right ▶",
                style = MaterialTheme.typography.labelMedium,
                color = if (earBalance > 0.02f) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = earBalance.coerceIn(-1f, 1f),
            onValueChange = onEarBalanceChange,
            valueRange = -1f..1f
        )

        Spacer(modifier = Modifier.height(8.dp))
        LabeledPercentSlider(
            label = "🛡 Noise suppression",
            value = noiseSuppressionLevel,
            onValueChange = onNoiseSuppressionChange
        )

        Spacer(modifier = Modifier.height(8.dp))
        LabeledPercentSlider(
            label = "📈 Dynamic compression",
            value = dynamicsLevel,
            onValueChange = onDynamicsChange
        )

        Spacer(modifier = Modifier.height(8.dp))
        LabeledPercentSlider(
            label = "🗣 My own voice reduction",
            value = ownVoiceLevel,
            onValueChange = onOwnVoiceChange
        )

        Spacer(modifier = Modifier.height(8.dp))
        LabeledPercentSlider(
            label = "🔥 Extra loudness",
            value = extraLoudness,
            onValueChange = onExtraLoudnessChange
        )

        Spacer(modifier = Modifier.height(8.dp))
        // Mic focus: 0 = near (own voice), 0.5 = neutral, 1 = far (e.g. a TV).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "👤 Near",
                style = MaterialTheme.typography.labelMedium,
                color = if (proximityFocus < 0.45f) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
            )
            HarkText(
                text = "🎯 Mic focus",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            )
            Text(
                text = "Far 📺",
                style = MaterialTheme.typography.labelMedium,
                color = if (proximityFocus > 0.55f) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = proximityFocus.coerceIn(0f, 1f),
            onValueChange = onProximityChange,
            valueRange = 0f..1f
        )

        Spacer(modifier = Modifier.height(16.dp))
        // Reset everything back to defaults if the sliders get mixed up.
        Surface(
            onClick = onResetControls,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
        ) {
            HarkText(
                text = "↺  Reset all controls",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                ),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            )
        }
    }
}

@Composable
private fun LabeledPercentSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        HarkText(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        )
        HarkText(
            text = "${(value.coerceIn(0f, 1f) * 100f).roundToInt()}%",
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        )
    }
    Slider(
        value = value.coerceIn(0f, 1f),
        onValueChange = onValueChange,
        valueRange = 0f..1f
    )
}
