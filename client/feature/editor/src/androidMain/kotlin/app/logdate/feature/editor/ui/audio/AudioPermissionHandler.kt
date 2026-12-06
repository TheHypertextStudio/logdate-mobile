package app.logdate.feature.editor.ui.audio

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.logdate.client.permissions.PermissionManager
import app.logdate.client.permissions.PermissionType
import app.logdate.ui.motion.ContentSwap
import io.github.aakira.napier.Napier
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.allow_microphone_access
import logdate.client.feature.editor.generated.resources.editor_audio_permission_request_description
import logdate.client.feature.editor.generated.resources.editor_audio_permission_settings_rationale
import logdate.client.feature.editor.generated.resources.editor_audio_post_grant_description
import logdate.client.feature.editor.generated.resources.open_app_settings
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * Wrapper component that handles audio recording permissions for Android.
 * If permissions are not granted, displays a request UI.
 * If permissions are granted, displays the audio editor content.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
actual fun AudioPermissionWrapper(content: @Composable () -> Unit) {
    // Get permission manager from Koin
    val permissionManager: PermissionManager = koinInject()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Track permission state
    var permissionState by remember {
        mutableStateOf(
            permissionManager.isPermissionGranted(PermissionType.MICROPHONE),
        )
    }

    var showRationale by remember { mutableStateOf(false) }
    var hasRequestedPermission by remember { mutableStateOf(false) }

    val refreshPermissionState = {
        val granted = permissionManager.isPermissionGranted(PermissionType.MICROPHONE)
        permissionState = granted
        showRationale = !granted && permissionManager.shouldShowRationale(PermissionType.MICROPHONE)
    }

    // Check permissions on initial load
    LaunchedEffect(Unit) {
        refreshPermissionState()
        Napier.d("Initial microphone permission state: $permissionState")
    }

    // Re-check when returning from system settings or a system permission dialog.
    DisposableEffect(lifecycleOwner, permissionManager) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    refreshPermissionState()
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Create permission launcher for microphone permission
    val requestAudioPermissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { isGranted: Boolean ->
            Napier.d("Microphone permission result: $isGranted")
            hasRequestedPermission = true
            permissionState = isGranted
            if (!isGranted) {
                showRationale = permissionManager.shouldShowRationale(PermissionType.MICROPHONE)
            }
        }

    // Function to request microphone permission using the Activity launcher
    val requestPermissions = {
        Napier.d("Requesting microphone permission")
        requestAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    ContentSwap(targetState = permissionState) { granted ->
        if (granted) {
            // Permissions granted, show content
            content()
        } else {
            // Permissions not granted, show request UI
            val openAppSettings = hasRequestedPermission && !showRationale
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp),
                ) {
                    Text(
                        text =
                            if (openAppSettings || showRationale) {
                                stringResource(Res.string.editor_audio_permission_settings_rationale)
                            } else {
                                stringResource(Res.string.editor_audio_permission_request_description)
                            },
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    ContentSwap(targetState = openAppSettings, contentAlignment = Alignment.TopCenter) { settings ->
                        if (settings) {
                            Button(
                                onClick = {
                                    permissionManager.openAppSettings()
                                },
                            ) {
                                Text(stringResource(Res.string.open_app_settings))
                            }
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Button(
                                    onClick = { requestPermissions() },
                                ) {
                                    Text(stringResource(Res.string.allow_microphone_access))
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = stringResource(Res.string.editor_audio_post_grant_description),
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
