package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasElement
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
 * @param onSlideChange called when a swipe or tap brings another slide into view
 */
@Composable
fun CanvasSurface(
    document: PostcardDocument,
    slide: Int,
    painter: CanvasPainter,
    images: CanvasImages,
    viewport: CanvasViewportState,
    onSlideChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    editing: CanvasEditing? = null,
    onElementTap: ((CanvasElement) -> Unit)? = null,
) {
    val margin = with(LocalDensity.current) { SurfaceMargin.toPx() }
    var isTouched by remember { mutableStateOf(false) }
    val snapLines = remember { SnapLines() }
    val haptics = rememberLogDateHaptics()

    // While a finger is down the fit stays put, so a growing postcard never moves under the finger.
    val content = remember(document.elements, painter) { painter.contentArea(document) }
    val subject = document.viewportSubject(slide, content)
    FollowSubject(viewport, subject, margin, isHeld = isTouched)

    val gestures =
        rememberUpdatedState(
            SurfaceGestures(
                document,
                painter,
                viewport,
                subject,
                margin,
                editing,
                onSlideChange,
                onTouch = { isTouched = it },
                snapLines = snapLines,
                haptics = haptics,
            ),
        )

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewport.resize(it.toSize(), isTouched) { size -> fitPosition(subject, size, margin) } }
            .pointerInput(viewport) { detectSurfaceGestures { gestures.value } }
            .pointerInput(viewport) {
                detectTapGestures { position -> gestures.value.onEmptyTap(position) }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            document.slideAreas(content).forEach { area ->
                val topLeft = viewport.toScreen(Offset(area.left, area.top))
                with(painter) { drawBackground(document.background, topLeft, Size(area.width, area.height) * viewport.scale) }
            }
        }
        CanvasElements(document, painter, images, viewport, editing, onElementTap)
        FrameOverlay(document, content, viewport)
        @StaticBranch(StaticBranchReason.OptionalSlot)
        if (editing != null) {
            GuideOverlay(document, editing.guides, viewport)
            SnapLineOverlay(snapLines, viewport)
            PresetTick(document.frame, isDragged = isTouched && editing.isFrameResizable, haptics)
            SelectionOutline(document.elements.find { it.id == editing.selectedElementId }, painter, viewport)
            FrameHandles(document, slide, content, viewport, isVisible = editing.isFrameResizable)
        }
    }
}

/** The slides' areas on the canvas. */
internal fun PostcardDocument.slideAreas(content: CanvasArea?): List<CanvasArea> = List(frame.imageCount) { frame.exportArea(it, content) }

/** How tall the canvas has to be to show a slide as wide as [width] allows. */
internal fun PostcardDocument.heightAcross(
    width: Dp,
    content: CanvasArea?,
): Dp = viewportSubject(slide = 0, content).heightAcross(width.value, SurfaceMargin.value).dp

private fun PostcardDocument.viewportSubject(
    slide: Int,
    content: CanvasArea?,
): ViewportSubject {
    val area = slideAreas(content).reduce(CanvasArea::union)
    return ViewportSubject(area, slideWidth = area.width / frame.imageCount, slide = slide)
}

/** Keeps the current slide in view by moving there. A change of size is fitted at once, while it is measured. */
@Composable
private fun FollowSubject(
    viewport: CanvasViewportState,
    subject: ViewportSubject,
    margin: Float,
    isHeld: Boolean,
) {
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(subject, viewport.size, viewport.isZoomed, isHeld) {
        if (isHeld || viewport.isZoomed || viewport.size.isEmpty()) return@LaunchedEffect
        viewport.animateTo(fitPosition(subject, viewport.size, margin), spec)
    }
}

@Composable
private fun CanvasElements(
    document: PostcardDocument,
    painter: CanvasPainter,
    images: CanvasImages,
    viewport: CanvasViewportState,
    editing: CanvasEditing?,
    onElementTap: ((CanvasElement) -> Unit)?,
) {
    val ordered = remember(document.elements) { document.elements.sortedBy { it.zIndex } }
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = viewport.scale / density
            scaleY = viewport.scale / density
            translationX = viewport.offset.x
            translationY = viewport.offset.y
        },
    ) {
        ordered.forEach { element ->
            key(element.id) {
                val isSelected = element.id == editing?.selectedElementId
                val onTap: (() -> Unit)? =
                    when {
                        editing != null -> ({ if (isSelected) editing.onOpen(element) else editing.onSelect(element.id) })
                        onElementTap != null && element is CanvasElement.Photo -> ({ onElementTap(element) })
                        else -> null
                    }
                CanvasElementNode(element, painter, images, isSelected, editing?.actions, onTap)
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
    element: CanvasElement,
    painter: CanvasPainter,
    images: CanvasImages,
    isSelected: Boolean,
    actions: CanvasElementActions?,
    onTap: (() -> Unit)?,
) {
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
            .canvasElementSemantics(element, isSelected, actions)
            .drawBehind {
                scale(density, density, Offset.Zero) { with(painter) { drawElement(element, images) } }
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

/** Fades what won't be exported and marks where one slide ends and the next begins. */
@Composable
private fun FrameOverlay(
    document: PostcardDocument,
    content: CanvasArea?,
    viewport: CanvasViewportState,
) {
    val outside = MaterialTheme.colorScheme.surfaceContainer
    val seam = MaterialTheme.colorScheme.surface
    val seamShade = MaterialTheme.colorScheme.onSurface
    val areas = document.slideAreas(content)
    Canvas(Modifier.fillMaxSize()) {
        val whole = areas.reduce(CanvasArea::union)
        val exported = viewport.toScreen(whole)
        val around =
            Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(Offset.Zero, size))
                addRect(exported)
            }
        drawPath(around, outside, alpha = OUTSIDE_FADE)

        val dash = SeamDash.toPx()
        areas.drop(1).forEach { area ->
            val x = viewport.toScreen(Offset(area.left, 0f)).x
            val from = Offset(x, exported.top)
            val to = Offset(x, exported.bottom)
            drawLine(seamShade, from, to, SeamWidth.toPx(), alpha = SEAM_SHADE)
            drawLine(seam, from, to, SeamWidth.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
        }
    }
}

/** The selected element's outline, with a handle on each corner. Handles keep their size at any zoom. */
@Composable
private fun SelectionOutline(
    element: CanvasElement?,
    painter: CanvasPainter,
    viewport: CanvasViewportState,
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Canvas(Modifier.fillMaxSize()) {
        if (element == null) return@Canvas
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

/** Bars on the edges of the slide in view while its size is being chosen. */
@Composable
private fun FrameHandles(
    document: PostcardDocument,
    slide: Int,
    content: CanvasArea?,
    viewport: CanvasViewportState,
    isVisible: Boolean,
) {
    val accent = MaterialTheme.colorScheme.primary
    val opacity by animateFloatAsState(if (isVisible) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec())
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = opacity }) {
        val frame = viewport.toScreen(document.frame.exportArea(slide, content))
        drawRect(accent, frame.topLeft, frame.size, style = Stroke(OutlineWidth.toPx()))
        val length = FrameHandleLength.toPx()
        val width = FrameHandleWidth.toPx()
        document.frame.draggableEdges().forEach { edge ->
            val middle = edge.middleOf(frame)
            val along = if (edge.isHorizontal) Offset(length / 2, 0f) else Offset(0f, length / 2)
            drawLine(accent, middle - along, middle + along, width, StrokeCap.Round)
        }
    }
}

private val SurfaceMargin = 16.dp
private val SeamWidth = 1.dp
private val SeamDash = 5.dp
private val OutlineWidth = 2.dp
private val HandleRadius = 6.dp
private val FrameHandleLength = 32.dp
private val FrameHandleWidth = 6.dp

private const val OUTSIDE_FADE = 0.86f
private const val SEAM_SHADE = 0.35f
