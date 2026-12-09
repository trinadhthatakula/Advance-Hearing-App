package com.thivyanstudios.hark.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.thivyanstudios.hark.R
import com.thivyanstudios.hark.ui.theme.HarkTheme

@Composable
internal fun MicrophonePermissionDialog(onDismiss: () -> Unit, onOpenSettings: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(stringResource(R.string.microphone_permission_message)) },
        confirmButton = {
            TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.open_app_settings)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Preview
@Composable
private fun MicrophonePermissionDialogPreview() {
    HarkTheme { MicrophonePermissionDialog(onDismiss = {}, onOpenSettings = {}) }
}
