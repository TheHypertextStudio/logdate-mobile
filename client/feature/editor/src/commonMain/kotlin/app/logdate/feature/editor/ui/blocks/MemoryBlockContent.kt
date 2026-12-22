package app.logdate.feature.editor.ui.blocks

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.audio.AudioBlockEditor
import app.logdate.feature.editor.ui.camera.CapturedMediaType
import app.logdate.feature.editor.ui.editor.AudioBlockUiState
import app.logdate.feature.editor.ui.editor.CameraBlockUiState
import app.logdate.feature.editor.ui.editor.EntryBlockUiState
import app.logdate.feature.editor.ui.editor.HandwritingBlockUiState
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.feature.editor.ui.editor.MediaBlockUiState
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.feature.editor.ui.editor.VideoBlockUiState
import app.logdate.feature.editor.ui.editor.delegate.PendingAudioResolver
import app.logdate.feature.editor.ui.editor.mediaPresentation
import app.logdate.feature.editor.ui.handwriting.HandwritingCanvas
import app.logdate.feature.editor.ui.image.ImageBlockPreview
import app.logdate.feature.editor.ui.image.ImagePickerContent
import app.logdate.feature.editor.ui.image.describedAs
import app.logdate.feature.editor.ui.layout.clipEntryContentToSafeWindow
import app.logdate.feature.editor.ui.state.EditorBlockPresentation
import app.logdate.feature.editor.ui.text.TextBlockContent
import app.logdate.feature.editor.ui.text.rememberInlineMarkdownVisualTransformation
import app.logdate.feature.editor.ui.video.VideoPickerContent
import app.logdate.feature.editor.ui.video.VideoPlayerContent
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.common.MarkdownText
import app.logdate.ui.common.clickableButton
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaPaper
import app.logdate.ui.theme.onMediaScrim
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.add_a_caption
import logdate.client.feature.editor.generated.resources.ink_preview_description
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

@Suppress("ktlint:standard:function-naming")
@Composable
internal fun MemoryBlockContent(
    block: EntryBlockUiState,
    requestTextFocus: Boolean,
    isSelected: Boolean,
    editRequest: Int,
    onSelect: () -> Unit,
    onUpdate: (EntryBlockUiState) -> Unit,
    onRemove: () -> Unit,
    onAudioResolverReady: (Uuid, PendingAudioResolver) -> Unit,
    onPersistAudioRecordingTarget: suspend (Uuid, String, String?) -> Boolean = { _, _, _ -> true },
    onPhotoAspectRatioLoaded: (Uuid, Float) -> Unit = { _, _ -> },
    focusedTextHeight: Dp = 0.dp,
    unfinishedRecordingHeight: Dp = 420.dp,
    availableAudioHeight: Dp = Dp.Infinity,
    presentation: EditorBlockPresentation? = null,
) {
    if (presentation != null) {
        presentation.inline(onSelect)
        return
    }
    Column(Modifier.fillMaxWidth()) {
        // A block never changes type, so the swap only keys its content: targeting the type rather than the block
        // keeps edits from retargeting the swap on every keystroke. Empty and filled states swap below.
        ContentSwap(targetState = block::class) {
            when (val current = block) {
                is HandwritingBlockUiState -> {
                    HandwritingCanvas(
                        current.page,
                        Modifier.fillMaxWidth().height(240.dp).clickableButton(onClick = onSelect),
                        description = stringResource(Res.string.ink_preview_description),
                    )
                }

                is TextBlockUiState -> {
                    TextBlockContent(
                        current,
                        isExpanded = false,
                        requestEditingFocus = requestTextFocus || editRequest > 0,
                        focusRequestKey = editRequest,
                        minEditorHeight = (if (isSelected) focusedTextHeight else 0.dp).coerceAtLeast(240.dp),
                        onTextChanged = { onUpdate(current.copy(content = it)) },
                        onFocused = onSelect,
                    )
                }

                is ImageBlockUiState -> {
                    MemoryImage(current, isSelected, editRequest, onSelect, onUpdate, onPhotoAspectRatioLoaded)
                }

                is VideoBlockUiState -> {
                    ContentSwap(targetState = current, contentKey = { it.uri != null }) { video ->
                        if (video.uri == null) {
                            VideoPickerContent(
                                { uri, duration -> onUpdate(video.copy(uri = uri, durationMs = duration)) },
                                Modifier.fillMaxWidth().height(220.dp),
                            )
                        } else {
                            MemoryVideo(video, video.uri, isSelected, editRequest, onSelect, onUpdate)
                        }
                    }
                }

                is AudioBlockUiState -> {
                    AudioBlockEditor(
                        current,
                        onUpdate,
                        onRemove,
                        onAudioResolverReady,
                        onPersistRecordingTarget = onPersistAudioRecordingTarget,
                        modifier =
                            Modifier.fillMaxWidth().then(
                                if (current.uri == null) {
                                    Modifier.height(unfinishedRecordingHeight)
                                } else {
                                    Modifier
                                },
                            ),
                        inline = true,
                        selected = isSelected,
                        availableHeight = availableAudioHeight,
                    )
                }

                is CameraBlockUiState -> {
                    MemoryCamera(current, isSelected, editRequest, onSelect, onUpdate, onPhotoAspectRatioLoaded)
                }
            }
        }
        // Framed media and recordings keep their caption below; edge-to-edge media lays it over the picture.
        Presence(
            value =
                (block as? MediaBlockUiState)?.takeIf {
                    when {
                        it.mediaPresentation == PhotoPresentation.Framed -> true
                        it is CameraBlockUiState -> false
                        else -> it.uri == null || it.mediaPresentation == null
                    }
                },
        ) { media ->
            MemoryCaptionField(media, onSelect, onUpdate, editRequest)
        }
    }
}

/** An empty photo offers the picker; a chosen photo replaces it through the shared swap, keyed on whether it exists. */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun MemoryImage(
    block: ImageBlockUiState,
    isSelected: Boolean,
    editRequest: Int,
    onSelect: () -> Unit,
    onUpdate: (EntryBlockUiState) -> Unit,
    onPhotoAspectRatioLoaded: (Uuid, Float) -> Unit,
) {
    ContentSwap(targetState = block, contentKey = { it.uri != null }) { image ->
        if (image.uri == null) {
            ImagePickerContent({ onUpdate(image.copy(uri = it)) }, Modifier.fillMaxWidth().height(220.dp))
        } else {
            val framed = image.presentation == PhotoPresentation.Framed
            val inset by animateDpAsState(if (framed) 12.dp else 0.dp, label = "photoFrameInset")
            Box(Modifier.fillMaxWidth()) {
                ImageBlockPreview(
                    image,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = inset),
                    wrapToImage = true,
                    onAspectRatioLoaded = { onPhotoAspectRatioLoaded(image.id, it) },
                )
                Presence(
                    visible = !framed && (image.caption.isNotBlank() || isSelected || editRequest > 0),
                    modifier = Modifier.align(Alignment.BottomStart),
                    axis = PresenceAxis.None,
                ) {
                    MemoryCaptionField(image, onSelect, onUpdate, editRequest, overlay = true)
                }
            }
        }
    }
}

/** A camera photo or clip, framed or edge to edge like any other photo or video. */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun MemoryCamera(
    block: CameraBlockUiState,
    isSelected: Boolean,
    editRequest: Int,
    onSelect: () -> Unit,
    onUpdate: (EntryBlockUiState) -> Unit,
    onPhotoAspectRatioLoaded: (Uuid, Float) -> Unit,
) {
    ContentSwap(
        targetState = block,
        contentKey = { it.mediaType == CapturedMediaType.VIDEO && it.uri != null },
    ) { capture ->
        if (capture.mediaType == CapturedMediaType.VIDEO && capture.uri != null) {
            MemoryVideo(capture, capture.uri, isSelected, editRequest, onSelect, onUpdate)
        } else {
            val framed = capture.presentation == PhotoPresentation.Framed
            val inset by animateDpAsState(if (framed) 12.dp else 0.dp, label = "cameraFrameInset")
            Box(Modifier.fillMaxWidth()) {
                ImageBlockPreview(
                    ImageBlockUiState(
                        id = capture.id,
                        uri = capture.uri,
                        caption = capture.caption,
                        altText = capture.altText,
                        presentation = capture.presentation,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = inset),
                    wrapToImage = true,
                    onAspectRatioLoaded = { onPhotoAspectRatioLoaded(capture.id, it) },
                )
                Presence(
                    visible = !framed && (capture.caption.isNotBlank() || isSelected || editRequest > 0),
                    modifier = Modifier.align(Alignment.BottomStart),
                    axis = PresenceAxis.None,
                ) {
                    MemoryCaptionField(capture, onSelect, onUpdate, editRequest, overlay = true)
                }
            }
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
internal fun MemoryCaptionField(
    block: MediaBlockUiState,
    onSelect: () -> Unit,
    onUpdate: (EntryBlockUiState) -> Unit,
    editRequest: Int,
    modifier: Modifier = Modifier,
    overlay: Boolean = false,
) {
    val audio = block as? AudioBlockUiState
    Presence(value = audio?.takeIf { it.uri != null && it.caption.isNotBlank() }?.caption) { caption ->
        MarkdownText(
            content = caption,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
            modifier = modifier.clipEntryContentToSafeWindow().padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
    if (audio != null) return
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(editRequest) { if (editRequest > 0) focusRequester.requestFocus() }
    val color =
        if (overlay) {
            MaterialTheme.colorScheme.onMediaScrim
        } else if (block.mediaPresentation == PhotoPresentation.Framed) {
            MaterialTheme.colorScheme.onMediaPaper
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    // Value-based on purpose: the caption belongs to the editor's block state and returns through
    // the update callback, so a TextFieldState here would need two-way syncing that can drop
    // keystrokes when an older caption arrives. Moving the caption's TextFieldState into the block
    // state unblocks it, with the markdown styling as an OutputTransformation.
    @Suppress("DEPRECATION")
    BasicTextField(
        value = block.caption,
        visualTransformation = rememberInlineMarkdownVisualTransformation(),
        onValueChange = { caption ->
            onUpdate(
                when (block) {
                    is ImageBlockUiState -> block.copy(caption = caption)
                    is AudioBlockUiState -> block.copy(caption = caption)
                    is VideoBlockUiState -> block.copy(caption = caption)
                    is CameraBlockUiState -> block.copy(caption = caption)
                },
            )
        },
        modifier =
            modifier
                .clipEntryContentToSafeWindow()
                .fillMaxWidth()
                .testTag("memory_caption_${block.id}")
                .focusRequester(focusRequester)
                .onFocusChanged { if (it.isFocused) onSelect() }
                .then(
                    if (overlay) {
                        Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.mediaScrim)))
                    } else {
                        Modifier
                    },
                ).padding(16.dp)
                .heightIn(min = 32.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = color),
        cursorBrush = SolidColor(if (overlay) MaterialTheme.colorScheme.onMediaScrim else MaterialTheme.colorScheme.primary),
        decorationBox = { input ->
            Box {
                Presence(visible = block.caption.isEmpty(), axis = PresenceAxis.None) {
                    Text(stringResource(Res.string.add_a_caption), color = color.copy(alpha = 0.8f))
                }
                input()
            }
        },
    )
}

/**
 * A clip with its caption: framed clips sit on paper with the caption below, and edge-to-edge clips
 * lay the caption over the bottom of the video, where the player keeps no controls.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun MemoryVideo(
    block: MediaBlockUiState,
    uri: String,
    isSelected: Boolean,
    editRequest: Int,
    onSelect: () -> Unit,
    onUpdate: (EntryBlockUiState) -> Unit,
) {
    val framed = block.mediaPresentation == PhotoPresentation.Framed
    val inset by animateDpAsState(if (framed) 12.dp else 0.dp, label = "videoFrameInset")
    Box(Modifier.fillMaxWidth().padding(horizontal = inset), contentAlignment = Alignment.Center) {
        Box {
            VideoPlayerContent(uri, Modifier.heightIn(max = EntryVideoMaxHeight).describedAs(block.altText))
            Box(Modifier.matchParentSize()) {
                Presence(
                    visible = !framed && (block.caption.isNotBlank() || isSelected || editRequest > 0),
                    modifier = Modifier.align(Alignment.BottomStart),
                    axis = PresenceAxis.None,
                ) {
                    MemoryCaptionField(block, onSelect, onUpdate, editRequest, overlay = true)
                }
            }
        }
    }
}

/** Tall clips stop here so one clip can't fill the page. */
private val EntryVideoMaxHeight = 480.dp
