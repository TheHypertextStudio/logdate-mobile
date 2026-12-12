package app.logdate.feature.editor.ui.image

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.common.DeleteMediaButton
import app.logdate.feature.editor.ui.common.MediaFrame
import app.logdate.feature.editor.ui.common.OverlayCaptionField
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.common.MarkdownText
import app.logdate.ui.common.parseMarkdownDocument
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.notes.NoteMediaImage
import app.logdate.ui.notes.NoteMediaKind
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.delete_image
import logdate.client.ui.generated.resources.note_block_photo
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * A component that handles image display and editing within the editor.
 *
 * This component renders an image with optional caption and provides controls
 * for editing or deleting the image.
 *
 * @param block The image block state
 * @param onBlockUpdated Callback when the block is updated
 * @param onDeleteRequested Callback when the block should be deleted
 * @param modifier Modifier for layout customization
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun ImageBlockEditor(
    block: ImageBlockUiState,
    onBlockUpdated: (ImageBlockUiState) -> Unit,
    onDeleteRequested: () -> Unit,
    previewImagePainter: Painter? = null,
    modifier: Modifier = Modifier,
    isExpanded: Boolean = true,
) {
    var photoRatio by remember(block.uri) { mutableFloatStateOf(4f / 3f) }
    val intrinsic = previewImagePainter?.intrinsicSize
    val painterRatio = intrinsic?.let { it.width / it.height }
    val aspectRatio = painterRatio?.takeIf { it.isFinite() && it > 0f } ?: photoRatio

    // An empty photo block offers the picker; a chosen photo replaces it through the shared swap.
    ContentSwap(targetState = block, contentKey = { it.uri != null }) { image ->
        if (image.uri != null) {
            ContentSwap(targetState = isExpanded) { editing ->
                if (editing) {
                    PhotoEditorLayout(
                        aspectRatio = aspectRatio,
                        presentation = image.presentation,
                        modifier = modifier,
                        preview = {
                            ImageBlockPreview(
                                image,
                                previewImagePainter,
                                ContentScale.Fit,
                                Modifier.fillMaxSize(),
                                onAspectRatioLoaded = { photoRatio = it },
                            )
                            MediaActionsMenu(
                                presentation = image.presentation,
                                onPresentationChange = { onBlockUpdated(image.copy(presentation = it)) },
                                deleteLabel = stringResource(Res.string.delete_image),
                                onDeleteRequested = onDeleteRequested,
                                modifier = Modifier.align(Alignment.TopEnd),
                            )
                        },
                        editor = { color -> PhotoEditingControls(image, onBlockUpdated, captionColor = color) },
                    )
                } else {
                    Box(modifier = modifier.fillMaxWidth()) {
                        MediaFrame(
                            presentation = image.presentation,
                            aspectRatio = aspectRatio,
                            captionSpace = 0.dp,
                            modifier = Modifier.fillMaxWidth(),
                            caption = { color ->
                                ContentSwap(targetState = image.presentation) { mode ->
                                    when (mode) {
                                        // A print shows its caption only once there is one.
                                        PhotoPresentation.Framed -> {
                                            Presence(value = image.caption.takeIf { it.isNotBlank() }) { caption ->
                                                MarkdownText(
                                                    caption,
                                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = color),
                                                )
                                            }
                                        }

                                        PhotoPresentation.EdgeToEdge -> {
                                            OverlayCaptionField(
                                                image.caption,
                                                { onBlockUpdated(image.copy(caption = it)) },
                                                color = color,
                                            )
                                        }
                                    }
                                }
                            },
                        ) {
                            ImageBlockPreview(
                                image,
                                previewImagePainter,
                                ContentScale.Fit,
                                Modifier.fillMaxSize(),
                                onAspectRatioLoaded = { photoRatio = it },
                            )
                        }
                        DeleteMediaButton(
                            onClick = onDeleteRequested,
                            contentDescription = stringResource(Res.string.delete_image),
                            modifier = Modifier.align(Alignment.TopEnd),
                        )
                    }
                }
            }
        } else {
            ImagePickerContent(
                onImageSelected = { uri ->
                    onBlockUpdated(image.copy(uri = uri))
                },
                modifier = modifier.fillMaxSize(),
            )
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
internal fun ImageBlockPreview(
    block: ImageBlockUiState,
    painter: Painter? = null,
    contentScale: ContentScale = ContentScale.Fit,
    modifier: Modifier = Modifier,
    wrapToImage: Boolean = false,
    onAspectRatioLoaded: (Float) -> Unit = {},
) {
    var loadedRatio by remember(block.uri) { mutableFloatStateOf(0f) }
    val fallbackDescription = stringResource(UiRes.string.note_block_photo)
    val description =
        remember(block.caption, fallbackDescription) {
            parseMarkdownDocument(block.caption).plainText.ifBlank { fallbackDescription }
        }
    val intrinsic = painter?.intrinsicSize
    val ratio = if (intrinsic != null) intrinsic.width / intrinsic.height else loadedRatio
    // Until the photo has loaded, a wrapped preview holds a 4:3 loading surface instead of
    // collapsing to nothing.
    val wrapRatio = if (ratio.isFinite() && ratio > 0f) ratio else LOADING_RATIO
    val imageModifier = if (wrapToImage) modifier.aspectRatio(wrapRatio) else modifier
    // A painter is only supplied by previews and tests, and never changes on screen.
    @StaticBranch(StaticBranchReason.OptionalSlot)
    if (painter != null) {
        Image(painter, description, imageModifier, contentScale = contentScale)
    } else {
        // A block with no photo yet (an uncaptured camera block) has nothing to preview; only a
        // chosen photo that can't be read is a failure.
        Presence(value = block.uri) { uri ->
            NoteMediaImage(
                mediaRef = uri,
                kind = NoteMediaKind.Photo,
                contentDescription = description,
                modifier = imageModifier,
                contentScale = contentScale,
                onLoaded = { loaded ->
                    val size = loaded.intrinsicSize
                    val loadedValue = size.width / size.height
                    if (loadedValue.isFinite() && loadedValue > 0f && loadedRatio == 0f) {
                        loadedRatio = loadedValue
                        onAspectRatioLoaded(loadedValue)
                    }
                },
            )
        }
    }
}

private const val LOADING_RATIO = 4f / 3f

@Suppress("ktlint:standard:function-naming")
@Composable
expect fun ImagePickerContent(
    onImageSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
)
