package app.logdate.feature.postcards.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.model.ElementSize
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.exportArea
import app.logdate.ui.common.clickableButton
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.rememberLogDateHaptics
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/** What the canvas can change when it is being edited. Null when it is only looked at. */
class CanvasEditing(
    val selectedElementId: Uuid?,
    val actions: CanvasElementActions,
    val onSelect: (Uuid?) -> Unit,
    /** Opens an element that is already selected, such as words to change them. */
    val onOpen: (CanvasElement) -> Unit,
    /** Draws handles on the frame's edges so its size can be dragged. */
    val isFrameResizable: Boolean = false,
    val onResizeFrame: (width: Float, height: Float) -> Unit = { _, _ -> },
    /** The lines shown over the slides, and whether items line up as they are dragged. */
    val guides: Set<CanvasGuide> = emptySet(),
)

/**
 * The canvas on screen: the slides, everything on them, and what lies outside them, faded.
 *
 * One finger moves the selected element when it starts on it, and otherwise moves between slides. Two
 * fingers resize and turn the selected element, or zoom the canvas when nothing is selected. A tap selects.
 *
 * Slides fit between the viewport's [CanvasViewportState.covered] sides and run on under the controls there, to the
 * edges of the canvas.
 *
 * @param onSlideChange called when a swipe or tap brings another slide into view
 * @param elementsOpacity how strongly everything on the background shows, such as less while the background is drawn on
 * @param unfinished a stroke or shape still being drawn on the background
 * @param scene what is drawn, which lags behind [document] while a change glides into place
 */
@Composable
internal fun CanvasSurface(
    document: PostcardDocument,
    slide: Int,
    painter: CanvasPainter,
    images: CanvasImages,
    viewport: CanvasViewportState,
    onSlideChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    editing: CanvasEditing? = null,
    onElementTap: ((CanvasElement) -> Unit)? = null,
    elementsOpacity: Float = 1f,
    unfinished: () -> CanvasElement? = { null },
    scene: CanvasScene = remember(document, painter) { CanvasScene.of(document, painter) },
) {
    val margin = with(LocalDensity.current) { SurfaceMargin.toPx() }
    var isTouched by remember { mutableStateOf(false) }
    val snapLines = remember { SnapLines() }
    val haptics = rememberLogDateHaptics()

    // While a finger is down the fit stays put, so a growing postcard never moves under the finger.
    val content = remember(document.elements, painter) { painter.contentArea(document) }
    val selected = document.elements.find { it.id == editing?.selectedElementId }
    val subject = document.viewportSubject(slide, content, focus = selected?.let(painter::area))
    val arrangement = SlideArrangement(margin)
    val setting = rememberSlideSetting()
    val phase = LocalScreenPhase.current

    val gestures =
        rememberUpdatedState(
            SurfaceGestures(
                document,
                painter,
                viewport,
                subject,
                { arrangement },
                editing,
                onSlideChange,
                onTouch = { isTouched = it },
                snapLines = snapLines,
                haptics = haptics,
            ),
        )

    FollowSlides(viewport, isHeld = isTouched) { gestures.value.rest }

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .holdsSlides(viewport, isTouched, phase) { gestures.value.rest }
            .pointerInput(viewport) { detectSurfaceGestures { gestures.value } }
            .pointerInput(viewport) {
                detectTapGestures { position -> gestures.value.onEmptyTap(position) }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val position = viewport.slides.current
            if (phase.isLeaving) return@Canvas
            // Slides that were apart on the screen before are still coming together.
            if (!position.isOneCanvas) return@Canvas drawSlides(painter, scene, position, images, setting)
            withTransform({
                translate(position.offset.x, position.offset.y)
                scale(position.scale, position.scale, Offset.Zero)
            }) {
                drawBackdrop(painter, scene, images, unfinished())
            }
        }
        CanvasElements(scene, painter, images, viewport, editing, onElementTap, elementsOpacity)
        Canvas(Modifier.fillMaxSize()) {
            val position = viewport.slides.current
            if (phase.isLeaving || !position.isOneCanvas) return@Canvas
            val whole = position.onScreen(scene.whole, index = 0)
            fadeOutside(whole, position, phase.ground() ?: setting.ground)
            drawSeams(scene, position, setting)
            drawSlideShadow(whole, setting)
        }
        @StaticBranch(StaticBranchReason.OptionalSlot)
        if (editing != null) {
            GuideOverlay(document, editing.guides, viewport)
            SnapLineOverlay(snapLines, viewport)
            PresetTick(document.frame, isDragged = isTouched && editing.isFrameResizable, haptics)
            SelectionOutline(editing.selectedElementId, scene, painter, viewport)
            FrameHandles(document.frame, scene.slide(slide) ?: scene.slides.last(), viewport, isVisible = editing.isFrameResizable)
        }
    }
}

/** The slides' areas on the canvas. */
internal fun PostcardDocument.slideAreas(content: CanvasArea?): List<CanvasArea> = List(frame.imageCount) { frame.exportArea(it, content) }

/** How tall the canvas has to be to show a slide as wide as [width] allows. */
internal fun PostcardDocument.heightAcross(
    width: Dp,
    content: CanvasArea?,
): Dp = viewportSubject(slide = 0, content).heightAcross(width.value, SlideArrangement(SurfaceMargin.value)).dp

private fun PostcardDocument.viewportSubject(
    slide: Int,
    content: CanvasArea?,
    focus: CanvasArea? = null,
): ViewportSubject {
    val areas = slideAreas(content)
    val area = areas.reduce(CanvasArea::union)
    // Something across two slides is easiest to place while all of it shows.
    val isAcross = focus != null && focus.overlaps(areas[slide.coerceIn(areas.indices)]) && areas.count(focus::overlaps) > 1
    val middle = focus?.takeIf { isAcross }?.let { (it.left + it.right) / 2 }
    return ViewportSubject(area, slideWidth = area.width / frame.imageCount, slide = slide, focus = middle)
}

@Composable
private fun CanvasElements(
    scene: CanvasScene,
    painter: CanvasPainter,
    images: CanvasImages,
    viewport: CanvasViewportState,
    editing: CanvasEditing?,
    onElementTap: ((CanvasElement) -> Unit)?,
    opacity: Float,
) {
    val phase = LocalScreenPhase.current
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = viewport.scale / density
            scaleY = viewport.scale / density
            translationX = viewport.offset.x
            translationY = viewport.offset.y
            alpha = if (phase.isLeaving || !viewport.slides.current.isOneCanvas) 0f else opacity
        },
    ) {
        scene.elements.forEach { placed ->
            val element = placed.element
            key(element.id, placed.isGhost) {
                val isSelected = !placed.isGhost && element.id == editing?.selectedElementId
                val onTap: (() -> Unit)? =
                    when {
                        placed.isGhost -> null
                        editing != null -> ({ if (isSelected) editing.onOpen(element) else editing.onSelect(element.id) })
                        onElementTap != null && element is CanvasElement.Photo -> ({ onElementTap(element) })
                        else -> null
                    }
                CanvasElementNode(placed, painter, images, isSelected, editing?.actions, onTap)
            }
        }
    }
}

/**
 * One element as a node of its own, so screen readers, keyboards and tests can find it. A canvas unit is one
 * dp here; the layer around all elements zooms them together.
 */
@Composable
private fun CanvasElementNode(
    placed: SceneElement,
    painter: CanvasPainter,
    images: CanvasImages,
    isSelected: Boolean,
    actions: CanvasElementActions?,
    onTap: (() -> Unit)?,
) {
    val element = placed.element
    val size = painter.size(element)
    val interactions = remember { MutableInteractionSource() }
    Box(
        Modifier
            .placedAt(element, size)
            .graphicsLayer {
                rotationZ = element.transform.rotation
                scaleX = element.transform.scaleX
                scaleY = element.transform.scaleY
            }.then(if (onTap != null) Modifier.clickableButton(interactions, indication = null, onClick = onTap) else Modifier)
            .then(if (placed.isGhost) Modifier else Modifier.canvasElementSemantics(element, isSelected, actions))
            .drawBehind {
                scale(density, density, Offset.Zero) { drawSceneElement(painter, placed, images) }
            },
    )
}

private fun Modifier.placedAt(
    element: CanvasElement,
    size: ElementSize,
): Modifier =
    layout { measurable, _ ->
        val width = ceil(size.width * density).toInt()
        val height = ceil(size.height * density).toInt()
        val placeable = measurable.measure(Constraints.fixed(width, height))
        layout(0, 0) { placeable.place((element.transform.x * density).roundToInt(), (element.transform.y * density).roundToInt()) }
    }

/** The selected element's outline, with a handle on each corner. Handles keep their size at any zoom. */
@Composable
private fun SelectionOutline(
    selectedId: Uuid?,
    scene: CanvasScene,
    painter: CanvasPainter,
    viewport: CanvasViewportState,
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    // It fades in place. Scaled in around the middle of the canvas, it would start off the item it outlines.
    Crossfade(selectedId, Modifier.fillMaxSize(), MaterialTheme.motionScheme.fastEffectsSpec()) { id ->
        Canvas(Modifier.fillMaxSize()) {
            val element = scene.find(id) ?: return@Canvas
            val corners = painter.corners(element).map(viewport::toScreen)
            val outline =
                Path().apply {
                    moveTo(corners.first().x, corners.first().y)
                    corners.drop(1).forEach { lineTo(it.x, it.y) }
                    close()
                }
            drawPath(outline, accent, style = Stroke(OutlineWidth.toPx()))
            corners.forEach { corner ->
                drawCircle(onAccent, HandleRadius.toPx(), corner)
                drawCircle(accent, HandleRadius.toPx(), corner, style = Stroke(OutlineWidth.toPx()))
            }
        }
    }
}

/** Bars on the edges of the slide in view while its size is being chosen. */
@Composable
private fun FrameHandles(
    canvasFrame: CanvasFrame,
    area: CanvasArea,
    viewport: CanvasViewportState,
    isVisible: Boolean,
) {
    val accent = MaterialTheme.colorScheme.primary
    val opacity by animateFloatAsState(if (isVisible) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec())
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = opacity }) {
        val frame = viewport.toScreen(area)
        drawRect(accent, frame.topLeft, frame.size, style = Stroke(OutlineWidth.toPx()))
        val length = FrameHandleLength.toPx()
        val width = FrameHandleWidth.toPx()
        canvasFrame.draggableEdges().forEach { edge ->
            val middle = edge.middleOf(frame)
            val along = if (edge.isHorizontal) Offset(length / 2, 0f) else Offset(0f, length / 2)
            drawLine(accent, middle - along, middle + along, width, StrokeCap.Round)
        }
    }
}

private val SurfaceMargin = 16.dp
private val OutlineWidth = 2.dp
private val HandleRadius = 6.dp
private val FrameHandleLength = 32.dp
private val FrameHandleWidth = 6.dp
