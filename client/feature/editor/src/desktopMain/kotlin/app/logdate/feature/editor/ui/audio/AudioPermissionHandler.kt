package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.client.permissions.PermissionManager
import app.logdate.client.permissions.PermissionStatus
import app.logdate.client.permissions.PermissionType
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import io.github.aakira.napier.Napier
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.allow_access
import logdate.client.feature.editor.generated.resources.continue_anyway
import logdate.client.feature.editor.generated.resources.editor_audio_permission_system_prompt_description
import logdate.client.feature.editor.generated.resources.editor_audio_permission_system_settings_hint
import logdate.client.feature.editor.generated.resources.microphone_access
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * Desktop implementation of audio permission wrapper
 *
 * This implementation verifies microphone access permission using the PermissionManager.
 * On desktop, this typically checks system permissions rather than app permissions.
 * If permission is needed, it shows a dialog to guide the user.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
actual fun AudioPermissionWrapper(content: @Composable () -> Unit) {
    val permissionManager: PermissionManager = koinInject()

    var showPermissionDialog by remember { mutableStateOf(false) }
    var permissionGranted by remember {
        mutableStateOf(permissionManager.isPermissionGranted(PermissionType.MICROPHONE))
    }

    // Check permission on first composition
    LaunchedEffect(Unit) {
        try {
            // Check via the permission manager
            permissionGranted = permissionManager.isPermissionGranted(PermissionType.MICROPHONE)

            // If not granted, show dialog to request
            if (!permissionGranted) {
                showPermissionDialog = true
            }
        } catch (e: Exception) {
            Napier.e("Error checking microphone permission: ${e.message}", e)
            // Default to assuming permission is granted on desktop
            permissionGranted = true
        }
    }

    if (permissionGranted) {
        content()
    }

    // Show permission dialog if needed
    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = {
                showPermissionDialog = false
                // On desktop, closing this dialog means continuing without permission
                // In a real implementation, we would check the result of a system permission request
                permissionGranted = true
            },
            title = { Text(stringResource(Res.string.microphone_access), modifier = Modifier.headingText()) },
            text = {
                Column {
                    Text(
                        stringResource(Res.string.editor_audio_permission_system_prompt_description),
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        stringResource(Res.string.editor_audio_permission_system_settings_hint),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        // Request the permission
                        permissionManager.requestPermission(PermissionType.MICROPHONE) { result ->
                            permissionGranted = result.status == PermissionStatus.GRANTED
                        }
                        showPermissionDialog = false
                    },
                ) {
                    Text(stringResource(Res.string.allow_access))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPermissionDialog = false
                        // For desktop, we might want to let the user try anyway
                        permissionGranted = true
                    },
                ) {
                    Text(stringResource(Res.string.continue_anyway))
                }
            },
        )
    }
}
