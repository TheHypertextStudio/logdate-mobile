package app.logdate.feature.editor.ui.camera

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.common.DeleteMediaButton
import app.logdate.feature.editor.ui.editor.CameraBlockUiState
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.feature.editor.ui.formatMediaDuration
import app.logdate.feature.editor.ui.image.PhotoEditingControls
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.platform.rememberSystemReduceMotion
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.captured_photo
import logdate.client.feature.editor.generated.resources.delete_media
import logdate.client.feature.editor.generated.resources.play_video
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

/**
 * Editor component for camera-captured media blocks.
 * Displays either the captured media with caption editing, or the camera capture UI.
 *
 * @param block The camera block state
 * @param onBlockUpdated Callback when the block is updated
 * @param onDeleteRequested Callback when the block should be deleted
 * @param modifier Modifier for layout customization
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun CameraBlockEditor(
    block: CameraBlockUiState,
    onBlockUpdated: (CameraBlockUiState) -> Unit,
    onDeleteRequested: () -> Unit,
    onPersistCaptureTarget: suspend (Uuid, String, CapturedMediaType) -> Boolean = { _, _, _ -> false },
    modifier: Modifier = Modifier,
) {
    val reduceMotion = rememberSystemReduceMotion().value
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    // Each side keeps its own snapshot of the block, so the leaving viewfinder never sees the new uri.
    AnimatedContent(
        targetState = block,
        contentKey = { it.uri != null },
        transitionSpec = {
            when {
                reduceMotion -> {
                    EnterTransition.None togetherWith ExitTransition.None
                }

                // The shot settles into the card from the viewfinder's full frame.
                targetState.uri != null -> {
                    val settle = fadeIn(effects) + scaleIn(spatial, initialScale = CAPTURED_SHOT_START_SCALE)
                    settle togetherWith fadeOut(effects)
                }

                else -> {
                    fadeIn(effects) togetherWith fadeOut(effects)
                }
            }
        },
        label = "cameraBlockPhase",
        modifier = modifier,
    ) { shown ->
        if (shown.uri != null) {
            CapturedMediaContent(
                block = shown,
                onBlockUpdated = onBlockUpdated,
                onDiscardMedia = {
                    onBlockUpdated(
                        shown.copy(
                            uri = null,
                            caption = "",
                            durationMs = 0,
                        ),
                    )
                },
            )
        } else {
            CameraCaptureContent(
                pendingFilePath = shown.pendingFilePath,
                onPrepareCaptureTarget = { path, type -> onPersistCaptureTarget(shown.id, path, type) },
                onMediaCaptured = { uri, mediaType, durationMs ->
                    onBlockUpdated(
                        shown.copy(
                            uri = uri,
                            pendingFilePath = null,
                            mediaType = mediaType,
                            durationMs = durationMs,
                        ),
                    )
                },
                onClose = onDeleteRequested,
                modifier = Modifier.fillMaxSize(),
                initialCaptureMode = shown.initialCaptureMode,
            )
        }
    }
}

/** The captured shot starts at the viewfinder's edge-to-edge size and settles into its inset card. */
private const val CAPTURED_SHOT_START_SCALE = 1.04f

/**
 * Displays captured media (photo or video) with caption editing and delete option.
 *
 * The shot sits in a rounded card cut to its own shape, with the caption and delete button on a row
 * beneath it, the same as a chosen photo. Nothing covers the picture, and the card's corners line up
 * with the picture rather than with empty space around it.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun CapturedMediaContent(
    block: CameraBlockUiState,
    onBlockUpdated: (CameraBlockUiState) -> Unit,
    onDiscardMedia: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var loadedRatio by remember(block.uri) { mutableFloatStateOf(0f) }
    val ratio =
        when {
            block.mediaType == CapturedMediaType.VIDEO -> VIDEO_CARD_RATIO
            loadedRatio > 0f -> loadedRatio
            else -> LOADING_CARD_RATIO
        }
    BoxWithConstraints(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        // The card and the caption row beneath it share one width: the shot's, fitted to the space.
        val spareHeight = (maxHeight - CAPTION_ROW_HEIGHT).coerceAtLeast(0.dp)
        val cardWidth = minOf(maxWidth, spareHeight * ratio)
        Column(Modifier.width(cardWidth)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .clip(RoundedCornerShape(CAPTURED_CARD_CORNER))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                ContentSwap(targetState = block, contentKey = { it.mediaType }) { media ->
                    when (media.mediaType) {
                        CapturedMediaType.PHOTO -> {
                            AsyncImage(
                                model =
                                    ImageRequest
                                        .Builder(LocalPlatformContext.current)
                                        .data(media.uri)
                                        .build(),
                                contentDescription = media.caption.ifBlank { stringResource(Res.string.captured_photo) },
                                contentScale = ContentScale.Fit,
                                onSuccess = { loaded ->
                                    val size = loaded.painter.intrinsicSize
                                    val value = size.width / size.height
                                    if (value.isFinite() && value > 0f) loadedRatio = value
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        CapturedMediaType.VIDEO -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        painter = PlatformIcons.play(),
                                        contentDescription = stringResource(Res.string.play_video),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = formatDuration(media.durationMs),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = CAPTION_ROW_HEIGHT, max = CAPTION_ROW_MAX_HEIGHT),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    PhotoEditingControls(
                        ImageBlockUiState(id = block.id, uri = block.uri, caption = block.caption),
                        onBlockUpdated = { onBlockUpdated(block.copy(caption = it.caption)) },
                    )
                }
                DeleteMediaButton(
                    onClick = onDiscardMedia,
                    contentDescription = stringResource(Res.string.delete_media),
                )
            }
        }
    }
}

private val CAPTION_ROW_HEIGHT = 64.dp

// Bounds the caption's own scroll, including while the block is measured without a height limit.
private val CAPTION_ROW_MAX_HEIGHT = 160.dp
private val CAPTURED_CARD_CORNER = 28.dp
private const val LOADING_CARD_RATIO = 3f / 4f
private const val VIDEO_CARD_RATIO = 9f / 16f

/**
 * Formats a duration in milliseconds to a MM:SS string.
 */
private fun formatDuration(durationMs: Long): String = formatMediaDuration(durationMs, true)

/**
 * Platform-specific camera capture content.
 * Shows an inline preview with camera controls.
 *
 * @param onMediaCaptured Callback when media is captured, providing URI, type, and duration
 * @param onClose Callback when the user closes the camera without capturing
 * @param modifier Modifier for layout customization
 * @param initialCaptureMode Whether the camera opens ready for photos or video
 */
@Suppress("ktlint:standard:function-naming")
@Composable
expect fun CameraCaptureContent(
    onMediaCaptured: (uri: String, mediaType: CapturedMediaType, durationMs: Long) -> Unit,
    onClose: () -> Unit,
    pendingFilePath: String? = null,
    onPrepareCaptureTarget: suspend (String, CapturedMediaType) -> Boolean = { _, _ -> false },
    modifier: Modifier = Modifier,
    remoteControl: CameraRemoteControl = CameraRemoteControl.None,
    initialCaptureMode: CaptureMode = CaptureMode.PHOTO,
)
