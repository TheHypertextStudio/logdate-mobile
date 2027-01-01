package app.logdate.feature.postcards.ui
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberLogDateHaptics
import app.logdate.ui.theme.Spacing

/** What the open tool needs, beside the canvas. Photos and words to add take the rest of the height where they always show. */
@Composable
internal fun Workspace.SidePanel(
    material: MaterialPlace,
    modifier: Modifier,
) {
    val isMaterialOpen = material == MaterialPlace.ALWAYS
    val shown = open?.takeUnless { isMaterialOpen && it == OpenControls.Panel(EditorPanel.MATERIAL) }
    Presence(visible = isMaterialOpen || shown != null, axis = PresenceAxis.Horizontal, clips = false) {
        BoxWithConstraints(modifier) {
            val height = maxHeight
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
                Presence(value = shown, clips = false) { controls ->
                    val change = SurfaceChange(SurfaceEdge.END, isMain = !isMaterialOpen && open != null)
                    HeldSurface(Held.Controls(controls), Modifier.fillMaxSize(), change)
                }
                Presence(visible = isMaterialOpen, modifier = Modifier.weight(1f, fill = isMaterialOpen), clips = false) {
                    PanelSurface(SurfaceChange(SurfaceEdge.END, isMain = true)) { Material(Modifier.fillMaxSize(), onClose = null, height) }
                }
            }
        }
    }
}

/**
 * The surface that holds the toolbar or what the open tool needs, and grows from one into the other.
 *
 * @param materialModifier sizes the photos and words to add, which would take all the room there is
 */
@Composable
internal fun Workspace.HeldSurface(
    held: Held,
    materialModifier: Modifier,
    change: SurfaceChange,
    modifier: Modifier = Modifier,
    material: MaterialPlace = MaterialPlace.WITH_TOOLS,
    isVertical: Boolean = false,
) {
    val haptics = rememberLogDateHaptics()
    ControlSurface(held, contentKey = { it.kind }, look = { it.look() }, change = change, modifier = modifier) { shown ->
        val open = (shown as? Held.Controls)?.open
        when {
            shown is Held.Bar -> {
                ToolbarFor(shown, material, isVertical)
            }

            open is OpenControls.Words -> {
                WordsPanel(draft, isCaption = open.editing is TextEditing.Caption, fonts = painter.fonts, onDone = ::finishWords)
            }

            open == OpenControls.Drawing -> {
                DrawPanel(state, drawing, onDone = ::closeTools)
            }

            open == OpenControls.Panel(EditorPanel.SIZE) -> {
                SizePanel(
                    document = state.document,
                    onFormat = { viewModel.setFormat(it, content) },
                    onSize = { viewModel.setSize(it, content) },
                    onTitle = viewModel::setTitle,
                    guides = state.guides,
                    onGuide = viewModel::setGuide,
                    onDone = ::closeTools,
                )
            }

            open == OpenControls.Panel(EditorPanel.SLIDES) -> {
                SlidesPanel(
                    frame = state.document.frame,
                    slide = state.slide,
                    onMove = {
                        haptics.detentTick()
                        viewModel.moveSlide(state.slide, it, painter::size)
                    },
                    onRemove = { viewModel.removeSlide(state.slide, painter::size) },
                    onArrangeAgain = viewModel::arrangeAgain,
                    onDone = ::closeTools,
                )
            }

            open == OpenControls.Panel(EditorPanel.BACKGROUND) -> {
                BackgroundPanel(
                    state,
                    photoColors,
                    BackgroundActions(
                        onBackground = viewModel::setBackground,
                        onAdjust = viewModel::adjustBackground,
                        onLetGo = viewModel::endContinuousEdit,
                        onDrawing = { isDrawing ->
                            show(EditorPanel.BACKGROUND)
                            if (isDrawing) viewModel.startDrawing(DrawingLayer.BACKGROUND) else viewModel.setActiveTool(CanvasTool.SELECT)
                        },
                        onClearDrawing = viewModel::clearBackgroundDrawing,
                        drawing = drawing,
                    ),
                    onDone = ::closeTools,
                )
            }

            else -> {
                Material(materialModifier.fillMaxWidth(), onClose = ::closeTools)
            }
        }
    }
}

@Composable
private fun Workspace.Material(
    modifier: Modifier,
    onClose: (() -> Unit)?,
    wholeHeight: Dp? = null,
) = MaterialPanel(
    day = state.day,
    allPhotos = state.allPhotos,
    stickers = state.shelfStickers,
    usedUris =
        remember(state.document.elements) {
            state.document.elements
                .filterIsInstance<CanvasElement.Photo>()
                .mapTo(mutableSetOf()) { it.mediaUri }
        },
    isReplacing = replacing != null,
    onPhoto = ::placePhoto,
    onWords = { viewModel.addWords(it, painter.inkOver(state.document, wordsSpot), wordsSpot.x, wordsSpot.y) },
    onSticker = { viewModel.addSticker(it.id, viewport.center.x, viewport.center.y) },
    onClose = onClose,
    modifier = modifier,
    wholeHeight = wholeHeight,
)
