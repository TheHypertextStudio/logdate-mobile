package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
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
 * @param start controls at the side reading starts from, as tall as what is below the bar
 * @param end controls at the other side, just as tall
 * @param strip the small pictures of the slides, under the canvas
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
 * view fits between them while the ones beside it run on to the window's edges. As a control comes or goes,
 * the slides make way smoothly.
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
    val endGround = remember { mutableFloatStateOf(0f) }
    val slots =
        listOf(canvas, controls.top, controls.start, controls.end, controls.strip, controls.bottom, { EndGround { endGround.floatValue } })
    Layout(contents = slots, modifier = modifier) { measurables, constraints ->
        val (canvasSlot, topSlot, startSlot, endSlot, stripSlot) = measurables
        val (bottomSlot, groundSlot) = measurables.drop(5)
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val isLtr = layoutDirection == LayoutDirection.Ltr
        val insetLeft = insets.getLeft(this, layoutDirection)
        val insetRight = insets.getRight(this, layoutDirection)
        val insetTop = insets.getTop(this)
        val insetBottom = insets.getBottom(this)

        val topBar = topSlot.fit((width - insetLeft - insetRight), height)
        val top = insetTop + topBar.height
        val sideHeight = height - top - insetBottom

        val start = startSlot.fit(width, sideHeight)
        val startSide = side(start.width, if (isLtr) insetLeft else insetRight)
        val end = endSlot.fit((width - startSide.covered).coerceAtLeast(0), sideHeight)
        val endSide = side(end.width, if (isLtr) insetRight else insetLeft)
        val free = (width - startSide.covered - endSide.covered).coerceAtLeast(0)

        val bottomLimit = if (canvasHeight == null) sideHeight else (sideHeight * BOTTOM_SHARE).roundToInt()
        val bottom = bottomSlot.fit((free - 2 * BottomMargin.roundToPx()).coerceAtLeast(0), bottomLimit)
        val bottomEdge = maxOf(insetBottom, minOf(bottom.height, BottomMargin.roundToPx()))
        val room = (height - top - bottomEdge - bottom.height).coerceAtLeast(0)

        val wanted = canvasHeight?.invoke(free.toDp())?.roundToPx() ?: 0
        val gap = Spacing.sm.roundToPx()
        val stripRoom =
            (room - wanted - gap)
                .coerceIn(SlideStripHeights.start.roundToPx(), SlideStripHeights.endInclusive.roundToPx())
                .coerceAtMost(room)
        val strip = stripSlot.fit(free, stripRoom)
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
        // A panel is too wide for slides to show on both sides of it, so they end where it starts.
        endGround.floatValue = ((end.width - ToolbarWidth.toPx()) / PanelGrowth.toPx()).coerceIn(0f, 1f)
        val groundWidth = if (end.width == 0) 0 else endSide.covered + GroundFade.roundToPx()
        val ground = groundSlot.map { it.measure(Constraints.fixed(groundWidth, height)) }
        val canvasShown = canvasSlot.map { it.measure(Constraints.fixed(width, height)) }

        layout(width, height) {
            canvasShown.forEach { it.place(0, 0) }
            ground.forEach { it.placeRelative(width - groundWidth, 0) }
            val stripTop = top + if (canvasHeight == null) (room - strip.height) / 2 else canvasRoom
            strip.placeables.forEach { it.placeRelative(startSide.covered + (free - it.width) / 2, stripTop) }
            bottom.placeables.forEach {
                it.placeRelative(startSide.covered + (free - it.width) / 2, height - bottomEdge - it.height)
            }
            topBar.placeables.forEach { it.place(insetLeft, insetTop) }
            start.placeables.forEach { it.placeRelative(startSide.edge, top) }
            end.placeables.forEach { it.placeRelative(width - endSide.edge - it.width, top) }
        }
    }
}

/** The ground beside the canvas, which slides fade into under a panel at the end. */
@Composable
private fun EndGround(opacity: () -> Float) {
    val ground = MaterialTheme.colorScheme.surfaceContainer
    Box(
        Modifier.drawBehind {
            if (size.isEmpty()) return@drawBehind
            val fade = GroundFade.toPx() / size.width
            val stops = arrayOf(0f to ground.copy(alpha = 0f), fade to ground, 1f to ground)
            val isLtr = layoutDirection == LayoutDirection.Ltr
            val brush =
                Brush.horizontalGradient(
                    *stops,
                    startX = if (isLtr) 0f else size.width,
                    endX = if (isLtr) size.width else 0f,
                )
            drawRect(brush, alpha = opacity())
        },
    )
}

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

/** How wide controls at the end have to be before slides stop running on under them, and how gradually that sets in. */
private val ToolbarWidth = 80.dp
private val PanelGrowth = 96.dp
private val GroundFade = 24.dp

/** The most of the height that controls at the bottom take from the canvas. */
private const val BOTTOM_SHARE = 0.6f
