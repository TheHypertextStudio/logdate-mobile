package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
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
 * The controls take the room they need and [onPadding] says how much of the canvas they cover, so the slide in
 * view fits between them while the ones beside it run on to the window's edges, under any toolbar or panel.
 * As a control comes or goes, the slides make way smoothly.
 *
 * The strip grows into height the slides can't use, up to [SlideStripHeights]. Anything beyond that is shared
 * out evenly above and below the slide and under the strip, so no single gap stands out.
 *
 * @param canvasHeight how tall the canvas has to be to show a slide across a width, or null where there is no
 * canvas. The strip then sits in the middle of the space.
 * @param insets the parts of the window the controls stay out of. The canvas runs under them.
 */
@Composable
internal fun FloatingLayout(
    canvasHeight: ((Dp) -> Dp)?,
    canvas: @Composable () -> Unit,
    controls: FloatingControls,
    onPadding: (CanvasPadding) -> Unit,
    modifier: Modifier = Modifier,
    insets: WindowInsets = WindowInsets(0),
) {
    val besideStrip = remember { CoveredSides() }
    val strip: @Composable () -> Unit = {
        CompositionLocalProvider(LocalCoveredSides provides besideStrip) { controls.strip() }
    }
    // Later ones lie over earlier ones, so the strip runs on under the controls at the sides.
    val slots = listOf(canvas, strip, controls.start, controls.end, controls.top, controls.bottom)
    Layout(contents = slots, modifier = modifier) { measurables, constraints ->
        val (canvasSlot, stripSlot, startSlot, endSlot, topSlot) = measurables
        val bottomSlot = measurables.last()
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val isLtr = layoutDirection == LayoutDirection.Ltr
        val insetLeft = insets.getLeft(this, layoutDirection)
        val insetRight = insets.getRight(this, layoutDirection)
        val insetTop = insets.getTop(this)
        val insetBottom = insets.getBottom(this)

        val topBar = topSlot.fit((width - insetLeft - insetRight), height)
        val top = insetTop + topBar.height
        // What stands at the sides keeps the same margin from every edge of the window, or more to clear a cutout or a bar.
        val sideTop = maxOf(top, SideMargin.roundToPx())
        val sideHeight = height - sideTop - maxOf(insetBottom, SideMargin.roundToPx())

        val start = startSlot.fit(width, sideHeight)
        val startSide = side(start.width, if (isLtr) insetLeft else insetRight)
        val end = endSlot.fit((width - startSide.covered).coerceAtLeast(0), sideHeight)
        val endSide = side(end.width, if (isLtr) insetRight else insetLeft)
        val free = (width - startSide.covered - endSide.covered).coerceAtLeast(0)

        val betweenBars = height - top - insetBottom
        val bottomLimit = if (canvasHeight == null) betweenBars else (betweenBars * BOTTOM_SHARE).roundToInt()
        val bottom = bottomSlot.fit((free - 2 * BottomMargin.roundToPx()).coerceAtLeast(0), bottomLimit)
        val bottomEdge = maxOf(insetBottom, minOf(bottom.height, BottomMargin.roundToPx()))
        val room = (height - top - bottomEdge - bottom.height).coerceAtLeast(0)

        val wanted = canvasHeight?.invoke(free.toDp())?.roundToPx() ?: 0
        val gap = Spacing.sm.roundToPx()
        val stripRoom =
            (room - wanted - gap)
                .coerceIn(SlideStripHeights.start.roundToPx(), SlideStripHeights.endInclusive.roundToPx())
                .coerceAtMost(room)
        besideStrip.start = startSide.covered.toDp()
        besideStrip.end = endSide.covered.toDp()
        val strip = stripSlot.fit(width, stripRoom)
        // The gap comes and goes with the strip, so nothing jumps when the strip is hidden.
        val visible = if (stripRoom == 0) 0f else strip.height.toFloat() / stripRoom
        val spare = (room - wanted - gap - strip.height).coerceAtLeast(0)
        val belowStrip = ((gap + spare / 3) * visible).roundToInt()
        val canvasRoom = (room - strip.height - belowStrip).coerceAtLeast(0)

        onPadding(
            CanvasPadding(
                left = (if (isLtr) startSide.covered else endSide.covered).toFloat(),
                top = top.toFloat(),
                right = (if (isLtr) endSide.covered else startSide.covered).toFloat(),
                bottom = (height - top - canvasRoom).toFloat(),
            ),
        )
        val canvasShown = canvasSlot.map { it.measure(Constraints.fixed(width, height)) }

        layout(width, height) {
            canvasShown.forEach { it.place(0, 0) }
            val stripTop = top + if (canvasHeight == null) (room - strip.height) / 2 else canvasRoom
            strip.placeables.forEach { it.place(0, stripTop) }
            bottom.placeables.forEach {
                it.placeRelative(startSide.covered + (free - it.width) / 2, height - bottomEdge - it.height)
            }
            topBar.placeables.forEach { it.place(insetLeft, insetTop) }
            start.placeables.forEach { it.placeRelative(startSide.edge, sideTop) }
            end.placeables.forEach { it.placeRelative(width - endSide.edge - it.width, sideTop) }
        }
    }
}

/** How much of the strip the controls at each side cover. Changes only lay the strip out again. */
private class CoveredSides : PaddingValues {
    var start by mutableStateOf(0.dp)
    var end by mutableStateOf(0.dp)

    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = if (layoutDirection == LayoutDirection.Ltr) start else end

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = if (layoutDirection == LayoutDirection.Ltr) end else start

    override fun calculateTopPadding(): Dp = 0.dp

    override fun calculateBottomPadding(): Dp = 0.dp
}

/** What to keep clear at both ends of a strip that runs across the window under a [FloatingLayout]'s controls. */
internal val LocalCoveredSides = staticCompositionLocalOf<PaddingValues> { PaddingValues() }

/** Lays this out between the controls around the canvas instead of across all of it. */
internal fun Modifier.betweenControls(viewport: CanvasViewportState): Modifier =
    layout { measurable, constraints ->
        val padding = viewport.padding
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
