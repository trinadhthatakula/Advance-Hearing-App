package com.thivyanstudios.hark.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thivyanstudios.hark.service.CaptionStatus
import com.thivyanstudios.hark.R
import com.thivyanstudios.hark.ui.SoundEvent
import com.thivyanstudios.hark.ui.theme.HarkText

@Composable
fun TranscribeScreen(
    isStreaming: Boolean,
    transcription: String,
    activeSoundEvents: List<SoundEvent>,
    onClearTranscription: () -> Unit,
    onSave: () -> Unit,
    captionStatus: CaptionStatus,
    onShareTranscription: (String) -> Unit,
    fontSize: Float = 22f,
    navigationClearance: Dp = 0.dp
) {
    var confirmDiscard by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val clipboardManager = LocalClipboardManager.current
    var showCopyFeedback by remember { mutableStateOf(false) }

    // Automatically scroll to the bottom when new text arrives
    LaunchedEffect(transcription) {
        if (transcription.isNotEmpty()) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Scaffold(
        topBar = {
            if (isStreaming && captionStatus == CaptionStatus.Ready) {
                TranscriptionHeader()
            }
        },
        bottomBar = {
            if (transcription.isNotBlank()) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = navigationClearance + 8.dp)
                ) {
                    Text("Stopping listening saves the remaining captions to History.", style = MaterialTheme.typography.bodySmall)
                    FlowRow {
                        TextButton(onClick = onSave) { Text("Save to History") }
                        TextButton(onClick = { confirmDiscard = true }) { Text("Discard") }
                        TextButton(onClick = { onShareTranscription(transcription) }) { Text("Share") }
                        TextButton(onClick = {
                            clipboardManager.setText(AnnotatedString(transcription))
                            showCopyFeedback = true
                        }) { Text(if (showCopyFeedback) "Copied" else "Copy") }
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
                .padding(bottom = if (transcription.isBlank()) navigationClearance else 0.dp)
        ) {
            if (transcription.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    val icon = Icons.Rounded.RecordVoiceOver
                    val title = when {
                        !isStreaming -> stringResource(R.string.transcribe_mic_off)
                        captionStatus == CaptionStatus.Ready -> stringResource(R.string.transcribe_empty_text)
                        captionStatus == CaptionStatus.Loading -> "Preparing live captions"
                        else -> "Captions unavailable"
                    }
                    val subtitle = if (captionStatus == CaptionStatus.Ready) "Speak to begin. Stopping listening saves captions to History." else captionStatus.description()

                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    HarkText(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    HarkText(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp)
                        .verticalScroll(scrollState)
                ) {
                    Spacer(modifier = Modifier.height(24.dp))
                    
                    SelectionContainer {
                        Column {
                            Text(
                                text = transcription,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = fontSize.sp,
                                    lineHeight = (fontSize * 1.5).sp,
                                    fontWeight = FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(48.dp))
                }
            }

            // Sound Event Applets at the bottom
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(bottom = 12.dp, start = 16.dp, end = 80.dp) // Adjusted to be above navbar
            ) {
                AnimatedVisibility(
                    visible = activeSoundEvents.isNotEmpty(),
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        items(activeSoundEvents) { event ->
                            SoundEventChip(event)
                        }
                    }
                }
            }
            
            // Subtle gradient at the top to indicate more content/scroll
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(MaterialTheme.colorScheme.background, Color.Transparent)
                        )
                    )
            )
        }
    }

    if (confirmDiscard) {
        AlertDialog(onDismissRequest = { confirmDiscard = false }, title = { Text("Discard live captions?") },
            text = { Text("These captions will be removed without adding them to History.") },
            confirmButton = { TextButton(onClick = { onClearTranscription(); confirmDiscard = false }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Cancel") } })
    }

    if (showCopyFeedback) {
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(2000)
            showCopyFeedback = false
        }
    }
}

@Composable
fun TranscriptionHeader() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding(),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.95f)
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Static, calm indicator instead of a jumping bar
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), CircleShape)
            )
            
            Spacer(modifier = Modifier.width(12.dp))
            
            Text(
                text = "Live Transcription",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SoundEventChip(event: SoundEvent) {
    val (color, icon) = when (event.label) {
        "Music" -> Color(0xFFE91E63) to Icons.Default.MusicNote
        "Laughter" -> Color(0xFFFF9800) to Icons.Default.SentimentSatisfiedAlt
        "Applause" -> Color(0xFF4CAF50) to Icons.Default.ThumbUp
        "Doorbell" -> Color(0xFF2196F3) to Icons.Default.NotificationsActive
        "Dog Bark" -> Color(0xFF795548) to Icons.Default.Pets
        "Siren" -> Color(0xFFF44336) to Icons.Default.Warning
        else -> MaterialTheme.colorScheme.secondary to Icons.Default.SettingsVoice
    }

    Surface(
        color = Color.Transparent,
        shape = CircleShape,
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.5f), CircleShape)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = event.label,
                color = color,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)
            )
        }
    }
}
