package app.logdate.feature.editor.ui.blocks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.camera.CapturedMediaType
import app.logdate.feature.editor.ui.editor.AudioBlockUiState
import app.logdate.feature.editor.ui.editor.CameraBlockUiState
import app.logdate.feature.editor.ui.editor.EntryBlockUiState
import app.logdate.feature.editor.ui.editor.HandwritingBlockUiState
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.feature.editor.ui.editor.VideoBlockUiState
import app.logdate.feature.editor.ui.formatMediaDuration
import app.logdate.feature.editor.ui.handwriting.HandwritingCanvas
import app.logdate.feature.editor.ui.image.ImageBlockPreview
import app.logdate.feature.editor.ui.layout.EditorBlockCornerRadius
import app.logdate.ui.common.MarkdownPreviewText
import app.logdate.ui.common.parseMarkdownDocument
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.notes.NoteMediaKind
import app.logdate.ui.notes.ProportionalNoteMedia
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.ink_preview_description
import org.jetbrains.compose.resources.stringResource

/** Passive entry context: it has no editor callbacks and cannot change capture ownership. */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun EntryContextPreview(
    blocks: List<EntryBlockUiState>,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val itemFade = motion.defaultEffectsSpec<Float>()
    val itemFadeOut = motion.fastEffectsSpec<Float>()
    val itemPlacement = motion.defaultEffectsSpec<IntOffset>()
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("editor_passive_context"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding =
            androidx.compose.foundation.layout
                .PaddingValues(8.dp),
    ) {
        items(blocks, key = { it.id }) { block ->
            Surface(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .animateItem(fadeInSpec = itemFade, placementSpec = itemPlacement, fadeOutSpec = itemFadeOut)
                        .testTag("context_block_${block.id}"),
                shape = RoundedCornerShape(EditorBlockCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                // A block never changes type, so the swap only keys its preview.
                ContentSwap(targetState = block::class) {
                    when (val current = block) {
                        is HandwritingBlockUiState -> {
                            HandwritingCanvas(
                                current.page,
                                Modifier.fillMaxWidth().height(240.dp),
                                description = stringResource(Res.string.ink_preview_description),
                                paperColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                adaptInkToPaper = true,
                            )
                        }

                        is TextBlockUiState -> {
                            MarkdownPreviewText(current.content, Modifier.padding(24.dp), maxLines = 8)
                        }

                        is ImageBlockUiState -> {
                            Presence(value = current.takeIf { it.uri != null }) { image ->
                                ImageBlockPreview(image, wrapToImage = true)
                            }
                        }

                        is CameraBlockUiState -> {
                            ContentSwap(targetState = current, contentKey = { it.mediaType == CapturedMediaType.VIDEO }) {
                                capture,
                                ->
                                if (capture.mediaType == CapturedMediaType.VIDEO) {
                                    ContextVideo(capture.uri, capture.caption)
                                } else {
                                    Presence(value = capture.uri) { uri ->
                                        ImageBlockPreview(
                                            ImageBlockUiState(id = capture.id, uri = uri),
                                            wrapToImage = true,
                                        )
                                    }
                                }
                            }
                        }

                        is AudioBlockUiState -> {
                            Column(Modifier.padding(24.dp), verticalArrangement = PresenceArrangement.spacedBy(12.dp)) {
                                Text(
                                    formatMediaDuration(current.duration, true),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Presence(value = current.transcription.takeIf { it.isNotBlank() }) { transcription ->
                                    Text(
                                        transcription,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 8,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        is VideoBlockUiState -> {
                            ContextVideo(current.uri, current.caption)
                        }
                    }
                }
            }
        }
    }
}

/** A video in passive context: its frame and its caption, never a label standing in for either. */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun ContextVideo(
    uri: String?,
    caption: String,
) {
    Column {
        Presence(value = uri) { mediaRef ->
            ProportionalNoteMedia(
                mediaRef = mediaRef,
                kind = NoteMediaKind.Video,
                contentDescription = parseMarkdownDocument(caption).plainText.ifBlank { null },
                maxHeight = 320.dp,
            )
        }
        Presence(value = caption.takeIf { it.isNotBlank() }) { text ->
            MarkdownPreviewText(text, Modifier.padding(24.dp))
        }
    }
}
