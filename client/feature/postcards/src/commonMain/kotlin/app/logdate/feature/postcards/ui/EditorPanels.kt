@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ArrowRightAlt
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterFrames
import androidx.compose.material.icons.outlined.FlipToFront
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Rectangle
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.ShapeKind
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.common.headingText
import app.logdate.ui.common.rememberControlledSliderState
import app.logdate.ui.common.sliderValue
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.flow.drop
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_arrange
import logdate.client.feature.postcards.generated.resources.postcards_caption
import logdate.client.feature.postcards.generated.resources.postcards_edge_to_edge
import logdate.client.feature.postcards.generated.resources.postcards_edit_words
import logdate.client.feature.postcards.generated.resources.postcards_framed
import logdate.client.feature.postcards.generated.resources.postcards_guide_grid
import logdate.client.feature.postcards.generated.resources.postcards_guide_margins
import logdate.client.feature.postcards.generated.resources.postcards_guide_snap
import logdate.client.feature.postcards.generated.resources.postcards_guides
import logdate.client.feature.postcards.generated.resources.postcards_move_left
import logdate.client.feature.postcards.generated.resources.postcards_move_right
import logdate.client.feature.postcards.generated.resources.postcards_name
import logdate.client.feature.postcards.generated.resources.postcards_open_day
import logdate.client.feature.postcards.generated.resources.postcards_remove_slide
import logdate.client.feature.postcards.generated.resources.postcards_replace
import logdate.client.feature.postcards.generated.resources.postcards_shape_arrow
import logdate.client.feature.postcards.generated.resources.postcards_shape_circle
import logdate.client.feature.postcards.generated.resources.postcards_shape_line
import logdate.client.feature.postcards.generated.resources.postcards_shape_rectangle
import logdate.client.feature.postcards.generated.resources.postcards_size
import logdate.client.feature.postcards.generated.resources.postcards_size_custom
import logdate.client.feature.postcards.generated.resources.postcards_size_drag
import logdate.client.feature.postcards.generated.resources.postcards_size_free
import logdate.client.feature.postcards.generated.resources.postcards_size_height
import logdate.client.feature.postcards.generated.resources.postcards_size_width
import logdate.client.feature.postcards.generated.resources.postcards_text_size
import logdate.client.feature.postcards.generated.resources.postcards_to_front
import logdate.client.feature.postcards.generated.resources.postcards_tool_color
import logdate.client.feature.postcards.generated.resources.postcards_tool_draw
import logdate.client.feature.postcards.generated.resources.postcards_tool_highlighter
import logdate.client.feature.postcards.generated.resources.postcards_tool_pen
import logdate.client.feature.postcards.generated.resources.postcards_tool_slides
import logdate.client.feature.postcards.generated.resources.postcards_tool_text
import logdate.client.ui.generated.resources.common_done
import logdate.client.ui.generated.resources.common_remove
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import logdate.client.ui.generated.resources.Res as UiRes

/** A tool's controls under the canvas, with a name and a way out. */
@Composable
internal fun EditorPanelFrame(
    title: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    isDoneEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.widthIn(max = PanelMaxWidth).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.lg),
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).headingText(),
                )
                TextButton(onClick = onDone, enabled = isDoneEnabled, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(UiRes.string.common_done))
                }
            }
            content()
        }
    }
}

/** Chooses postcard or carousel, the proportions, and the name. */
@Composable
internal fun SizePanel(
    document: PostcardDocument,
    onFormat: (CanvasFormat) -> Unit,
    onSize: (CanvasSize?) -> Unit,
    onTitle: (String) -> Unit,
    guides: Set<CanvasGuide>,
    onGuide: (CanvasGuide, Boolean) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val frame = document.frame
    val presets = CanvasSize.presets
    var isCustomOpen by rememberSaveable { mutableStateOf(frame.size != null && frame.size !in presets) }
    EditorPanelFrame(stringResource(Res.string.postcards_size), onDone, modifier) {
        ConnectedChoice(CanvasFormat.entries, frame.format, label = { stringResource(it.label) }, onSelect = onFormat)
        ScrollingRow {
            val sizes = if (frame.format == CanvasFormat.POSTCARD) listOf(null) + presets else presets
            sizes.forEach { size ->
                FilterChip(
                    selected = !isCustomOpen && frame.size == size,
                    onClick = {
                        isCustomOpen = false
                        onSize(size)
                    },
                    label = { Text(size?.let { "${it.width}:${it.height}" } ?: stringResource(Res.string.postcards_size_free)) },
                )
            }
            FilterChip(
                selected = isCustomOpen || (frame.size != null && frame.size !in presets),
                onClick = { isCustomOpen = true },
                label = { Text(stringResource(Res.string.postcards_size_custom)) },
            )
        }
        Presence(visible = isCustomOpen) {
            CustomSizeFields(frame.size ?: CanvasSize.PORTRAIT, onSize)
        }
        Text(
            stringResource(Res.string.postcards_size_drag),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        GuideChoices(guides, isFree = frame.isFree, onGuide)
        val title = rememberTextFieldState(document.title)
        LaunchedEffect(title) { snapshotFlow { title.text.toString() }.drop(1).collect(onTitle) }
        OutlinedTextField(
            state = title,
            label = { Text(stringResource(Res.string.postcards_name)) },
            lineLimits = TextFieldLineLimits.SingleLine,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The switches for help with laying things out. A free postcard has no edges yet, so nothing to draw lines on. */
@Composable
private fun GuideChoices(
    guides: Set<CanvasGuide>,
    isFree: Boolean,
    onGuide: (CanvasGuide, Boolean) -> Unit,
) {
    Text(
        stringResource(Res.string.postcards_guides),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Spacing.xs),
    )
    ScrollingRow {
        CanvasGuide.entries.forEach { guide ->
            val isOn = guide in guides
            FilterChip(
                selected = isOn,
                enabled = guide == CanvasGuide.SNAP || !isFree,
                onClick = { onGuide(guide, !isOn) },
                label = { Text(stringResource(guide.label)) },
            )
        }
    }
}

private val CanvasGuide.label: StringResource
    get() =
        when (this) {
            CanvasGuide.SNAP -> Res.string.postcards_guide_snap
            CanvasGuide.GRID -> Res.string.postcards_guide_grid
            CanvasGuide.MARGINS -> Res.string.postcards_guide_margins
        }

@Composable
private fun CustomSizeFields(
    size: CanvasSize,
    onSize: (CanvasSize) -> Unit,
) {
    val width = rememberTextFieldState(size.width.toString())
    val height = rememberTextFieldState(size.height.toString())
    LaunchedEffect(width, height) {
        snapshotFlow { width.text.toString().toIntOrNull() to height.text.toString().toIntOrNull() }.drop(1).collect { (w, h) ->
            if (w != null && h != null) CanvasSize.of(w, h)?.let(onSize)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        SizeField(width, Res.string.postcards_size_width, Modifier.weight(1f))
        Text(":", style = MaterialTheme.typography.titleMedium)
        SizeField(height, Res.string.postcards_size_height, Modifier.weight(1f))
    }
}

@Composable
private fun SizeField(
    state: TextFieldState,
    label: StringResource,
    modifier: Modifier,
) {
    OutlinedTextField(
        state = state,
        modifier = modifier,
        label = { Text(stringResource(label)) },
        lineLimits = TextFieldLineLimits.SingleLine,
        inputTransformation = InputTransformation.maxLengthTrim(4),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

/** Moves, removes and lays out slides. */
@Composable
internal fun SlidesPanel(
    frame: CanvasFrame,
    slide: Int,
    onMove: (to: Int) -> Unit,
    onRemove: () -> Unit,
    onArrangeAgain: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EditorPanelFrame(stringResource(Res.string.postcards_tool_slides), onDone, modifier) {
        EditorActionRow(
            listOf(
                EditorAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(Res.string.postcards_move_left), isEnabled = slide > 0) {
                    onMove(slide - 1)
                },
                EditorAction(
                    Icons.AutoMirrored.Outlined.ArrowForward,
                    stringResource(Res.string.postcards_move_right),
                    isEnabled = slide < frame.imageCount - 1,
                ) { onMove(slide + 1) },
                EditorAction(
                    Icons.Outlined.Delete,
                    stringResource(Res.string.postcards_remove_slide),
                    isEnabled = frame.imageCount > CanvasFrame.MIN_SLIDES,
                    onClick = onRemove,
                ),
                EditorAction(Icons.Outlined.AutoAwesomeMosaic, stringResource(Res.string.postcards_arrange), onClick = onArrangeAgain),
            ),
        )
    }
}

@Composable
internal fun BackgroundPanel(
    selected: String?,
    onColor: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EditorPanelFrame(stringResource(Res.string.postcards_tool_color), onDone, modifier) {
        ColorChoices(CanvasPalette.paper, selected, onColor)
    }
}

/** Chooses what dragging over the canvas draws, and in which color. */
@Composable
internal fun DrawPanel(
    tool: DrawingTool?,
    color: String,
    onInk: (InkTool) -> Unit,
    onShape: (ShapeKind) -> Unit,
    onColor: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EditorPanelFrame(stringResource(Res.string.postcards_tool_draw), onDone, modifier) {
        ScrollingRow {
            listOf(
                InkTool.PEN to Res.string.postcards_tool_pen,
                InkTool.HIGHLIGHTER to Res.string.postcards_tool_highlighter,
            ).forEach { (ink, label) ->
                FilterChip(selected = tool == DrawingTool.Stroke(ink), onClick = { onInk(ink) }, label = { Text(stringResource(label)) })
            }
            ShapeKind.entries.forEach { kind ->
                val name = stringResource(kind.label)
                FilterChip(
                    selected = tool == DrawingTool.Shape(kind),
                    onClick = { onShape(kind) },
                    label = { Icon(kind.icon, contentDescription = name) },
                )
            }
        }
        ColorChoices(CanvasPalette.ink, color, onColor)
    }
}

private val ShapeKind.label
    get() =
        when (this) {
            ShapeKind.RECTANGLE -> Res.string.postcards_shape_rectangle
            ShapeKind.CIRCLE -> Res.string.postcards_shape_circle
            ShapeKind.LINE -> Res.string.postcards_shape_line
            ShapeKind.ARROW -> Res.string.postcards_shape_arrow
        }

private val ShapeKind.icon
    get() =
        when (this) {
            ShapeKind.RECTANGLE -> Icons.Outlined.Rectangle
            ShapeKind.CIRCLE -> Icons.Outlined.Circle
            ShapeKind.LINE -> Icons.Outlined.HorizontalRule
            ShapeKind.ARROW -> Icons.AutoMirrored.Outlined.ArrowRightAlt
        }

/** What can be done with the selected element. */
class SelectionActions(
    val onPresentation: (PhotoPresentation) -> Unit,
    val onCaption: () -> Unit,
    val onReplace: () -> Unit,
    /** Null where there is no day to go to. */
    val onOpenDay: (() -> Unit)?,
    val onEditWords: () -> Unit,
    val onToFront: () -> Unit,
    val onRemove: () -> Unit,
)

@Composable
internal fun SelectionPanel(
    element: CanvasElement,
    actions: SelectionActions,
    modifier: Modifier = Modifier,
) {
    val toFront = EditorAction(Icons.Outlined.FlipToFront, stringResource(Res.string.postcards_to_front), onClick = actions.onToFront)
    val remove = EditorAction(Icons.Outlined.Delete, stringResource(UiRes.string.common_remove), onClick = actions.onRemove)
    val own =
        when (element) {
            is CanvasElement.Photo -> {
                listOfNotNull(
                    EditorAction(Icons.Outlined.Subtitles, stringResource(Res.string.postcards_caption), onClick = actions.onCaption),
                    EditorAction(Icons.Outlined.SwapHoriz, stringResource(Res.string.postcards_replace), onClick = actions.onReplace),
                    actions.onOpenDay?.let {
                        EditorAction(
                            Icons.Outlined.CalendarToday,
                            stringResource(Res.string.postcards_open_day),
                            onClick = it,
                        )
                    },
                )
            }

            is CanvasElement.Text -> {
                listOf(EditorAction(Icons.Outlined.Edit, stringResource(Res.string.postcards_edit_words), onClick = actions.onEditWords))
            }

            else -> {
                emptyList()
            }
        }
    Surface(
        modifier = modifier.widthIn(max = PanelMaxWidth).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
            Presence(value = element as? CanvasElement.Photo) { photo ->
                ConnectedChoice(
                    options = listOf(PhotoPresentation.Framed, PhotoPresentation.EdgeToEdge),
                    selected = photo.presentation,
                    label = {
                        stringResource(
                            if (it == PhotoPresentation.Framed) {
                                Res.string.postcards_framed
                            } else {
                                Res.string.postcards_edge_to_edge
                            },
                        )
                    },
                    icon = { if (it == PhotoPresentation.Framed) Icons.Outlined.FilterFrames else Icons.Outlined.Fullscreen },
                    onSelect = actions.onPresentation,
                )
            }
            EditorActionRow(own + toFront + remove)
        }
    }
}

/** Words being written, kept apart from the panel so folding or turning the device doesn't lose them. */
class WordsDraft(
    val text: TextFieldState,
    font: String,
    color: String,
    size: Float,
) {
    var font by mutableStateOf(font)
    var color by mutableStateOf(color)
    var size by mutableFloatStateOf(size)
}

/** The draft for what is being edited, filled with the words it has now. New words start in [newColor]. */
@Composable
internal fun rememberWordsDraft(
    state: CanvasEditorState,
    newColor: String,
): WordsDraft {
    val existing =
        when (val editing = state.textEditing) {
            is TextEditing.Existing -> state.document.elements.find { it.id == editing.elementId } as? CanvasElement.Text
            else -> null
        }
    val initial =
        when (val editing = state.textEditing) {
            is TextEditing.Caption -> (state.document.elements.find { it.id == editing.photoId } as? CanvasElement.Photo)?.caption.orEmpty()
            else -> existing?.content.orEmpty()
        }
    val key = state.textEditing.toString()
    val text = rememberSaveable(key, saver = TextFieldState.Saver) { TextFieldState(initial) }
    return remember(key, text) {
        WordsDraft(
            text = text,
            font = existing?.fontFamily ?: FontChoice.CAVEAT.id,
            color = existing?.color ?: newColor,
            size = existing?.fontSize ?: DEFAULT_TEXT_SIZE,
        )
    }
}

/** Writes words or a caption. A caption takes its look from its photo, so it only has the words. */
@Composable
internal fun WordsPanel(
    draft: WordsDraft,
    isCaption: Boolean,
    fonts: Map<String, FontFamily>,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(draft) { focus.requestFocus() }
    val title = stringResource(if (isCaption) Res.string.postcards_caption else Res.string.postcards_tool_text)
    EditorPanelFrame(title, onDone, modifier) {
        OutlinedTextField(
            state = draft.text,
            modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = title },
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = if (isCaption) null else fonts[draft.font]),
        )
        Presence(visible = !isCaption) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                ScrollingRow {
                    FontChoice.entries.forEach { font ->
                        FilterChip(
                            selected = draft.font == font.id,
                            onClick = { draft.font = font.id },
                            label = { Text(font.displayName, fontFamily = fonts[font.id]) },
                        )
                    }
                }
                val sizeLabel = stringResource(Res.string.postcards_text_size)
                Slider(
                    state = rememberControlledSliderState(draft.size, valueRange = TEXT_SIZES),
                    onValueChange = { draft.size = it.roundToInt().toFloat() },
                    modifier = Modifier.sliderValue(sizeLabel, draft.size.roundToInt().toString()),
                )
                ColorChoices(CanvasPalette.ink, draft.color, { draft.color = it })
            }
        }
    }
}

private val PanelMaxWidth = 560.dp
private val TEXT_SIZES = 16f..72f
