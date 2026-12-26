package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import app.logdate.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * What floats over a canvas, by where it sits. Anything left out takes no room.
 *
 * @param top a bar across the whole width
 * @param start controls at the side reading starts from, as tall as what is below the bar. They come with their margin.
 * @param end controls at the other side, just as tall
 * @param strip the small pictures of the slides, under the canvas and as wide as the window. It scrolls clear of the
 * controls at the sides with [LocalCoveredSides].
 * @param bottom controls at the bottom edge
 */
internal class FloatingControls(
    val top: @Composable () -> Unit = {},
    val start: @Composable () -> Unit = {},
    val end: @Composable () -> Unit = {},
    val strip: @Composable () -> Unit = {},
    val bottom: @Composable () -> Unit = {},
)

/**
 * A canvas that fills the window, with its [controls] floating over it.
 *
 * The controls take the room they need and [covered] says how much of the canvas they cover, so the slide in
 * view fits between them while the ones beside it run on to the window's edges, under any toolbar or panel.
 *
 * As a control comes or goes, the slides and the strip know at once where they will end up and move there in one go.
 * They don't follow the control's own size on its way, which would send them there by a detour.
 *
 * The strip grows into height the slides can't use, up to [SlideStripHeights]. Anything beyond that is shared
 * out evenly above and below the slide and under the strip, so no single gap stands out.
 *
 * @param canvasHeight how tall the canvas has to be to show a slide across a width, or null where there is no
 * canvas. The strip then sits in the middle of the space.
 * @param covered kept up to date with how much of the canvas the controls cover
 * @param insets the parts of the window the controls stay out of. The canvas runs under them.
 */
@Composable
internal fun FloatingLayout(
    canvasHeight: ((Dp) -> Dp)?,
    canvas: @Composable () -> Unit,
    controls: FloatingControls,
    covered: CoveredCanvas,
    modifier: Modifier = Modifier,
    insets: WindowInsets = WindowInsets(0),
) {
    val places = remember(covered) { FloatingPlaces(covered) }
    val besideStrip = LocalDensity.current.let { remember(covered, it) { CoveredSides(covered, it) } }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(places, spec) { places.follow(spec) }
    val stripControls: @Composable () -> Unit = {
        CompositionLocalProvider(LocalCoveredSides provides besideStrip) { controls.strip() }
    }
    // Later ones lie over earlier ones, so the strip runs on under the controls at the sides.
    val slots = listOf(stripControls, controls.start, controls.end, controls.top, controls.bottom)
    val around: @Composable () -> Unit = { ControlsAround(slots, places, canvasHeight, insets, Modifier.fadesWithControls()) }
    Layout(contents = listOf(canvas, around), modifier = modifier) { (canvasSlot, controlSlot), constraints ->
        val window = Constraints.fixed(constraints.maxWidth, constraints.maxHeight)
        // The controls say first how much they cover, so the slides fit between them from the start.
        val controlsShown = controlSlot.map { it.measure(window) }
        val canvasShown = canvasSlot.map { it.measure(window) }
        layout(window.maxWidth, window.maxHeight) {
            canvasShown.forEach { it.place(0, 0) }
            controlsShown.forEach { it.place(0, 0) }
        }
    }
}

/** The controls in their [slots], over whatever they float on. */
@Composable
private fun ControlsAround(
    slots: List<@Composable () -> Unit>,
    places: FloatingPlaces,
    canvasHeight: ((Dp) -> Dp)?,
    insets: WindowInsets,
    modifier: Modifier,
) {
    LookaheadScope {
        Layout(contents = slots, modifier = modifier) { measurables, constraints ->
            val (stripSlot, startSlot, endSlot, topSlot, bottomSlot) = measurables
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val around = placeControls(Slots(topSlot, startSlot, endSlot, bottomSlot), IntSize(width, height), insets, canvasHeight)
            val strip =
                if (isLookingAhead) {
                    val stripHeight = around.stripHeight(this)
                    places.open(IntSize(width, height), around.places(this, stripHeight, isStripShown = true).padding)
                    stripSlot.fit(width, stripHeight).also {
                        places.settle(IntSize(width, height), around.places(this, stripHeight, isStripShown = it.height > 0))
                    }
                } else {
                    stripSlot.fit(width, places.now.stripHeight.roundToInt())
                }

            layout(width, height) {
                strip.placeables.forEach { it.place(0, places.now.stripTop.roundToInt()) }
                with(around) { place() }
            }
        }
    }
}

/** The measured controls around the canvas, and the room they leave. */
private class PlacedControls(
    val window: IntSize,
    val insetLeft: Int,
    val insetTop: Int,
    val topBar: Fitted,
    val start: Fitted,
    val startSide: Side,
    val end: Fitted,
    val endSide: Side,
    val bottom: Fitted,
    val bottomEdge: Int,
    val sideTop: Int,
    val canvasHeight: ((Dp) -> Dp)?,
) {
    val top = insetTop + topBar.height
    val free = (window.width - startSide.covered - endSide.covered).coerceAtLeast(0)

    /** The height left for a slide with the strip under it. */
    val room = (window.height - top - bottomEdge - bottom.height).coerceAtLeast(0)

    private fun Density.wanted(): Int = canvasHeight?.invoke(free.toDp())?.roundToPx() ?: 0

    fun stripHeight(density: Density): Int =
        with(density) {
            (room - wanted() - Spacing.sm.roundToPx())
                .coerceIn(SlideStripHeights.start.roundToPx(), SlideStripHeights.endInclusive.roundToPx())
                .coerceAtMost(room)
        }

    fun places(
        scope: MeasureScope,
        stripHeight: Int,
        isStripShown: Boolean,
    ): Places =
        with(scope) {
            val gap = Spacing.sm.roundToPx()
            val spare = (room - wanted() - gap - stripHeight).coerceAtLeast(0)
            val underCanvas = if (isStripShown) stripHeight + gap + spare / 3 else 0
            val canvasRoom = (room - underCanvas).coerceAtLeast(0)
            val isLtr = layoutDirection == LayoutDirection.Ltr
            Places(
                padding =
                    CanvasPadding(
                        left = (if (isLtr) startSide.covered else endSide.covered).toFloat(),
                        top = top.toFloat(),
                        right = (if (isLtr) endSide.covered else startSide.covered).toFloat(),
                        bottom = (window.height - top - canvasRoom).toFloat(),
                    ),
                stripTop = (top + if (canvasHeight == null) (room - stripHeight) / 2 else canvasRoom).toFloat(),
                stripHeight = stripHeight.toFloat(),
                isStripShown = isStripShown,
            )
        }

    fun Placeable.PlacementScope.place() {
        bottom.placeables.forEach {
            it.placeRelative(startSide.covered + (free - it.width) / 2, window.height - bottomEdge - it.height)
        }
        topBar.placeables.forEach { it.place(insetLeft, insetTop) }
        start.placeables.forEach { it.placeRelative(startSide.edge, sideTop) }
        end.placeables.forEach { it.placeRelative(window.width - endSide.edge - it.width, sideTop) }
    }
}

private class Slots(
    val top: List<Measurable>,
    val start: List<Measurable>,
    val end: List<Measurable>,
    val bottom: List<Measurable>,
)

private fun MeasureScope.placeControls(
    slots: Slots,
    window: IntSize,
    insets: WindowInsets,
    canvasHeight: ((Dp) -> Dp)?,
): PlacedControls {
    val isLtr = layoutDirection == LayoutDirection.Ltr
    val insetLeft = insets.getLeft(this, layoutDirection)
    val insetRight = insets.getRight(this, layoutDirection)
    val insetTop = insets.getTop(this)
    val insetBottom = insets.getBottom(this)

    val topBar = slots.top.fit(window.width - insetLeft - insetRight, window.height)
    val top = insetTop + topBar.height
    // What stands at the sides keeps the same margin from every edge of the window, or more to clear a cutout or a bar.
    val sideTop = maxOf(top, SideMargin.roundToPx())
    val sideHeight = window.height - sideTop - maxOf(insetBottom, SideMargin.roundToPx())

    val start = slots.start.fit(window.width, sideHeight)
    val startSide = side(start.width, if (isLtr) insetLeft else insetRight)
    val end = slots.end.fit(window.width - startSide.covered, sideHeight)
    val endSide = side(end.width, if (isLtr) insetRight else insetLeft)
    val free = (window.width - startSide.covered - endSide.covered).coerceAtLeast(0)

    val betweenBars = window.height - top - insetBottom
    val bottomLimit = if (canvasHeight == null) betweenBars else (betweenBars * BOTTOM_SHARE).roundToInt()
    val bottom = slots.bottom.fit(free - 2 * BottomMargin.roundToPx(), bottomLimit)
    return PlacedControls(
        window = window,
        insetLeft = insetLeft,
        insetTop = insetTop,
        topBar = topBar,
        start = start,
        startSide = startSide,
        end = end,
        endSide = endSide,
        bottom = bottom,
        bottomEdge = maxOf(insetBottom, minOf(bottom.height, BottomMargin.roundToPx())),
        sideTop = sideTop,
        canvasHeight = canvasHeight,
    )
}

/** Where the strip goes, and how much of the canvas is covered. */
private data class Places(
    val padding: CanvasPadding = CanvasPadding(),
    val stripTop: Float = 0f,
    val stripHeight: Float = 0f,
    val isStripShown: Boolean = false,
) {
    fun toList(): List<Float> = listOf(padding.left, padding.top, padding.right, padding.bottom, stripTop, stripHeight)
}

/** Where things end up, and where they are on their way there. */
@Stable
private class FloatingPlaces(
    private val covered: CoveredCanvas,
) {
    var goal by mutableStateOf(Places())
        private set
    var now by mutableStateOf(Places())
        private set
    private var window = IntSize.Zero

    /** Says how much of a new window is covered before the strip is laid out in it, so the strip starts between the sides. */
    fun open(
        window: IntSize,
        padding: CanvasPadding,
    ) {
        if (window != this.window) covered.now = padding
    }

    /** Takes the places that were measured for [window]. In a new window everything starts out where it belongs. */
    fun settle(
        window: IntSize,
        next: Places,
    ) {
        val before = goal
        // A strip that leaves fades where it is, and one that comes back starts where it belongs.
        val places = if (next.isStripShown) next else next.copy(stripTop = before.stripTop, stripHeight = before.stripHeight)
        if (places != before) goal = places
        covered.goal = places.padding
        when {
            window != this.window -> move(places)
            next.isStripShown && !before.isStripShown -> now = now.copy(stripTop = next.stripTop, stripHeight = next.stripHeight)
        }
        this.window = window
    }

    suspend fun follow(spec: FiniteAnimationSpec<Float>) =
        followWithSpring(
            spec = spec,
            precision = List(goal.toList().size) { PRECISION },
            target = { goal.toList() },
            current = { now.toList() },
            onMove = { move(goal.copy(CanvasPadding(it[0], it[1], it[2], it[3]), it[4], it[5])) },
        )

    private fun move(to: Places) {
        now = to
        covered.now = to.padding
    }

    private companion object {
        /** In pixels: closer than this can't be seen. */
        const val PRECISION = 0.2f
    }
}

/** How much of the strip the controls at each side cover. Changes only lay the strip out again. */
private class CoveredSides(
    private val canvas: CoveredCanvas,
    private val density: Density,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
        with(density) {
            canvas.now.left
                .coerceAtLeast(0f)
                .toDp()
        }

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
        with(density) {
            canvas.now.right
                .coerceAtLeast(0f)
                .toDp()
        }

    override fun calculateTopPadding(): Dp = 0.dp

    override fun calculateBottomPadding(): Dp = 0.dp
}

/** What to keep clear at both ends of a strip that runs across the window under a [FloatingLayout]'s controls. */
internal val LocalCoveredSides = staticCompositionLocalOf<PaddingValues> { PaddingValues() }

/** Lays this out between the controls around the canvas instead of across all of it. */
internal fun Modifier.betweenControls(viewport: CanvasViewportState): Modifier =
    layout { measurable, constraints ->
        val padding = viewport.covered.now
        val width = constraints.maxWidth - (padding.left + padding.right).roundToInt()
        val height = constraints.maxHeight - (padding.top + padding.bottom).roundToInt()
        val placeable = measurable.measure(Constraints.fixed(width.coerceAtLeast(0), height.coerceAtLeast(0)))
        layout(constraints.constrainWidth(constraints.maxWidth), constraints.constrainHeight(constraints.maxHeight)) {
            placeable.place(padding.left.roundToInt(), padding.top.roundToInt())
        }
    }

private class Fitted(
    val placeables: List<Placeable>,
) {
    val width: Int = placeables.maxOfOrNull { it.width } ?: 0
    val height: Int = placeables.maxOfOrNull { it.height } ?: 0
}

private fun List<Measurable>.fit(
    maxWidth: Int,
    maxHeight: Int,
): Fitted {
    val limits = Constraints(maxWidth = maxWidth.coerceAtLeast(0), maxHeight = maxHeight.coerceAtLeast(0))
    return Fitted(map { it.measure(limits) })
}

/** How far a side's controls sit from the window's edge, and how much of the canvas they cover from there. */
private class Side(
    val edge: Int,
    val covered: Int,
)

/** The margin grows with the controls as they come in, so what is beside them never jumps. */
private fun MeasureScope.side(
    width: Int,
    inset: Int,
): Side {
    val edge = maxOf(inset, minOf(width, SideMargin.roundToPx()))
    return Side(edge, edge + width)
}

/** Material's margins for floating toolbars: 24dp beside a vertical one, 16dp under a horizontal one. */
private val SideMargin = 24.dp
private val BottomMargin = 16.dp

/** The most of the height that controls at the bottom take from the canvas. */
private const val BOTTOM_SHARE = 0.6f
