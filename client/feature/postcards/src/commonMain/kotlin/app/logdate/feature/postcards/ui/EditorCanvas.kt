package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.exportArea
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.common.CursorType
import app.logdate.ui.common.cursorIcon
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_add_photos
import logdate.client.feature.postcards.generated.resources.postcards_canvas_empty
import logdate.client.feature.postcards.generated.resources.postcards_fit
import org.jetbrains.compose.resources.stringResource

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
    BoxWithConstraints(modifier.fillMaxWidth().cursorIcon(if (state.drawingTool == null) CursorType.DEFAULT else CursorType.CROSSHAIR)) {
        val slidesInView =
            when {
                maxWidth < TwoSlidesWidth -> 1
                maxWidth < ThreeSlidesWidth -> 2
                else -> 3
            }
        CanvasSurface(
            document = state.document,
            slide = state.slide,
            painter = painter,
            images = images,
            viewport = viewport,
            slidesInView = slidesInView,
            onSlideChange = viewModel::showSlide,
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
            DrawingOverlay(tool, state.strokeColor, painter, viewport, onDrawn = viewModel::addDrawing)
        }
        Presence(
            visible = state.document.elements.isEmpty() && state.drawingTool == null,
            modifier = Modifier.align(Alignment.Center),
            axis = PresenceAxis.None,
        ) {
            CanvasMessage(stringResource(Res.string.postcards_canvas_empty), stringResource(Res.string.postcards_add_photos), onAddPhotos)
        }
        Presence(visible = viewport.isZoomed, modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.sm), axis = PresenceAxis.None) {
            FilledTonalIconButton(
                onClick = { viewport.isZoomed = false },
            ) { Icon(Icons.Outlined.FitScreen, stringResource(Res.string.postcards_fit)) }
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

/** Ink that reads at [spot]: light over a photo that reaches the edges, and dark on paper. */
internal fun CanvasPainter.inkOver(
    document: PostcardDocument,
    spot: Offset,
): String {
    val isOverPhoto =
        document.elements.any {
            it is CanvasElement.Photo && it.presentation == PhotoPresentation.EdgeToEdge &&
                isOn(
                    it,
                    spot,
                )
        }
    return if (isOverPhoto) CanvasPalette.LIGHT_INK else CanvasPalette.DARK_INK
}

private val TwoSlidesWidth = 560.dp
private val ThreeSlidesWidth = 900.dp

/** How far down a slide new words go. */
private const val WORDS_HEIGHT = 0.86f
private const val WORDS_GAP = 24f
private val MessageMaxWidth = 360.dp
