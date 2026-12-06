package app.logdate.feature.editor.ui.photovideo

import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.logdate.ui.motion.ContentSwap
import io.github.aakira.napier.Napier
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.camera_permission_not_granted
import logdate.client.feature.editor.generated.resources.loading_camera
import org.jetbrains.compose.resources.stringResource

@Composable
fun rememberSurfaceRequestState(): MutableState<SurfaceRequest?> = remember { mutableStateOf<SurfaceRequest?>(null) }

@Suppress("ktlint:standard:function-naming")
@Composable
actual fun LiveCameraPreview(
    canUseCamera: Boolean,
    cameraType: CameraType,
    modifier: Modifier,
) {
    ContentSwap(targetState = canUseCamera) { usable ->
        if (!usable) {
            Box(
                modifier =
                    modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.camera_permission_not_granted),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            BoundCameraPreview(cameraType = cameraType, modifier = modifier)
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun BoundCameraPreview(
    cameraType: CameraType,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val surfaceRequestState = rememberSurfaceRequestState()
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    val cameraSelector =
        remember(cameraType) {
            when (cameraType) {
                CameraType.FRONT -> CameraSelector.DEFAULT_FRONT_CAMERA
                CameraType.BACK -> CameraSelector.DEFAULT_BACK_CAMERA
            }
        }

    val preview =
        remember {
            Preview
                .Builder()
                .build()
                .apply {
                    setSurfaceProvider { newSurfaceRequest ->
                        surfaceRequestState.value = newSurfaceRequest
                    }
                }
        }

    LaunchedEffect(cameraType) {
        try {
            val provider = ProcessCameraProvider.awaitInstance(context)
            cameraProvider = provider

            provider.unbindAll()

            provider.bindToLifecycle(
                lifecycleOwner,
                cameraSelector,
                preview,
            )

            Napier.d("LiveCameraPreview: Camera bound successfully with $cameraType")
        } catch (e: Exception) {
            Napier.e("LiveCameraPreview: Failed to bind camera", e)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraProvider?.unbindAll()
            Napier.d("LiveCameraPreview: Camera unbound on dispose")
        }
    }

    val surfaceRequest = surfaceRequestState.value
    ContentSwap(targetState = surfaceRequest, contentKey = { it != null }) { request ->
        if (request != null) {
            CameraXViewfinder(
                surfaceRequest = request,
                implementationMode = ImplementationMode.EXTERNAL,
                modifier = modifier,
            )
        } else {
            Box(
                modifier =
                    modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.loading_camera),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
