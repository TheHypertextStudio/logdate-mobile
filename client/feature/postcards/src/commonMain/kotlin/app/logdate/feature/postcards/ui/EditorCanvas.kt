@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.exportArea
import app.logdate.feature.postcards.model.paper
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.common.CursorType
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.common.cursorIcon
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_add_photos
import logdate.client.feature.postcards.generated.resources.postcards_canvas_empty
import logdate.client.feature.postcards.generated.resources.postcards_fit
import logdate.client.ui.generated.resources.common_loading
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** The canvas with its drawing layer, and what to do when it is empty or zoomed. */
@Composable
internal fun EditorCanvas(
    state: CanvasEditorState,
    viewModel: CanvasEditorViewModel,
    painter: CanvasPainter,
    images: CanvasImages,
    viewport: CanvasViewportState,
    isFrameResizable: Boolean,
    onAddPhotos: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val draft = remember { DrawingDraft() }
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    // What lies on the background steps back while the background is drawn on, and fades in once it is laid out.
    val opacity by animateFloatAsState(
        when {
            !state.isReady -> 0f
            state.isDrawingOnBackground -> BEHIND_OPACITY
            else -> 1f
        },
        effects,
    )
    val loading = stringResource(UiRes.string.common_loading)
    Box(modifier.fillMaxWidth().cursorIcon(if (state.drawingTool == null) CursorType.DEFAULT else CursorType.CROSSHAIR)) {
        CanvasSurface(
            document = rememberMakingRoom(state.document),
            slide = state.slide,
            painter = painter,
            images = images,
            viewport = viewport,
            onSlideChange = viewModel::showSlide,
            modifier = if (state.isReady) Modifier else Modifier.semantics { contentDescription = loading },
            elementsOpacity = opacity,
            unfinished = { draft.element.takeIf { state.isDrawingOnBackground } },
            editing =
                CanvasEditing(
                    selectedElementId = state.selectedElementId,
                    actions = viewModel.elementActions,
                    onSelect = viewModel::selectElement,
                    onOpen = { if (it is CanvasElement.Text) viewModel.startTextEditing(it.id) },
                    isFrameResizable = isFrameResizable,
                    onResizeFrame = viewModel::dragFrame,
                    guides = state.guides,
                ),
        )
        Presence(value = state.drawingTool, axis = PresenceAxis.None) { tool ->
            DrawingOverlay(
                DrawingSettings(
                    tool = tool,
                    color = state.strokeColor,
                    size = state.strokeSize,
                    onDrawn = viewModel::addDrawing,
                    onErase = viewModel::erase,
                    onErased = viewModel::endContinuousEdit,
                ),
                draft,
                painter,
                viewport,
            )
        }
        Presence(visible = state.drawingTool != null && !state.isDrawingOnBackground, axis = PresenceAxis.None) {
            DraftOverlay(draft, painter, viewport)
        }
        Presence(
            visible = state.isReady && state.document.isBlank && state.drawingTool == null,
            axis = PresenceAxis.None,
        ) {
            Box(Modifier.betweenControls(viewport), contentAlignment = Alignment.Center) {
                CanvasMessage(
                    stringResource(Res.string.postcards_canvas_empty),
                    stringResource(Res.string.postcards_add_photos),
                    onAddPhotos,
                )
            }
        }
        Presence(visible = state.canAddSlides && !viewport.isZoomed && !isFrameResizable, axis = PresenceAxis.None) {
            AddSlideButtons(state.document, painter, viewport, onAdd = { viewModel.addSlide(painter::size, it) })
        }
        Presence(visible = viewport.isZoomed, axis = PresenceAxis.None) {
            Box(Modifier.betweenControls(viewport).padding(Spacing.sm), contentAlignment = Alignment.TopEnd) {
                val name = stringResource(Res.string.postcards_fit)
                IconTooltip(name) {
                    FilledTonalIconButton(onClick = { viewport.isZoomed = false }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Outlined.FitScreen, name)
                    }
                }
            }
        }
    }
}

/** A short message with one thing to do about it, in the middle of the space. */
@Composable
internal fun CanvasMessage(
    text: String,
    action: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = MessageMaxWidth),
        )
        Button(onClick = onAction, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) { Text(action) }
    }
}

/** Where new words go: low on the slide in view, or under everything on a free postcard, which grows to hold them. */
internal fun PostcardDocument.spotForWords(
    slide: Int,
    content: CanvasArea?,
): Offset {
    val area = frame.exportArea(slide, content)
    val y = if (frame.size == null && content != null) content.bottom + WORDS_GAP else area.top + area.height * WORDS_HEIGHT
    return Offset(area.left + area.width / 2, y)
}

/** Ink that reads at [spot]: light over a photo that reaches the edges or on dark paper, and dark otherwise. */
internal fun CanvasPainter.inkOver(
    document: PostcardDocument,
    spot: Offset,
): String {
    val under =
        document.elements
            .filterIsInstance<CanvasElement.Photo>()
            .filter { isOn(it, spot) }
            .maxByOrNull { it.zIndex }
    val background = document.background
    val isDark =
        when {
            under != null -> under.presentation == PhotoPresentation.EdgeToEdge
            background is CanvasBackground.Photo && background.fade < READABLE_FADE -> true
            else -> background.paper?.let { parseColor(it).luminance() < DARK_PAPER } == true
        }
    return if (isDark) CanvasPalette.LIGHT_INK else CanvasPalette.DARK_INK
}

/** How far down a slide new words go. */
private const val WORDS_HEIGHT = 0.86f
private const val WORDS_GAP = 24f
private const val BEHIND_OPACITY = 0.3f

/** A photo faded less than this still has to be read like a photo. */
private const val READABLE_FADE = 0.5f
private const val DARK_PAPER = 0.3f
private val MessageMaxWidth = 360.dp
