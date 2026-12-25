package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * The pieces of the editor, placed by [EditorLayout].
 *
 * @param canvasHeight how tall the canvas has to be to show a slide across a width
 * @param material the photos and words to add; true when it is always open, so it has no close button
 * @param tools the current tools; true leaves out the button for material that is already beside them, and the
 * last value is how tall material may get when the tools open it themselves
 */
internal class EditorParts(
    val topBar: @Composable (Modifier) -> Unit,
    val canvas: @Composable (Modifier) -> Unit,
    val canvasHeight: (Dp) -> Dp,
    val strip: @Composable (Modifier) -> Unit,
    val material: @Composable (Modifier, Boolean) -> Unit,
    val tools: @Composable (Modifier, Boolean, Dp) -> Unit,
)

/** Arranges the editor for the window and any fold through it. */
@Composable
internal fun EditorLayout(
    parts: EditorParts,
    isMaterialOpen: Boolean,
    modifier: Modifier = Modifier,
) {
    FoldableTabletopLayout(
        modifier = modifier.fillMaxSize(),
        topPane = { parts.canvas(Modifier.fillMaxSize()) },
        bottomPane = { pane ->
            parts.Arranged(if (pane.width >= RoomForTwo) EditorArrangement.HALF_WIDE else EditorArrangement.HALF, isMaterialOpen)
        },
        standardContent = {
            FoldableBookLayout(
                startPane = {
                    Column(Modifier.fillMaxSize()) {
                        parts.topBar(Modifier)
                        parts.CanvasAndTools(Modifier.weight(1f))
                    }
                },
                endPane = { parts.material(Modifier.fillMaxSize().padding(Spacing.sm), true) },
                standardContent = {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val arrangement =
                            when {
                                maxWidth >= WideWidth && maxHeight >= TallHeight -> EditorArrangement.WIDE
                                maxWidth > maxHeight && maxHeight < TallHeight -> EditorArrangement.BESIDE
                                else -> EditorArrangement.STACKED
                            }
                        parts.Arranged(arrangement, isMaterialOpen)
                    }
                },
            )
        },
    )
}

@Composable
private fun EditorParts.Arranged(
    arrangement: EditorArrangement,
    isMaterialOpen: Boolean,
) {
    @StaticBranch(StaticBranchReason.LayoutStructure)
    when (arrangement) {
        EditorArrangement.STACKED -> Stacked()
        EditorArrangement.BESIDE -> Beside(isMaterialOpen)
        EditorArrangement.WIDE -> Wide()
        EditorArrangement.HALF -> ControlColumn(isMaterialOpen)
        EditorArrangement.HALF_WIDE -> HalfWide()
    }
}

@Composable
private fun EditorParts.Stacked() {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(Modifier.fillMaxSize()) {
            topBar(Modifier)
            CanvasAndTools(Modifier.weight(1f), hasMaterialBeside = false, materialHeight = height * MATERIAL_SHARE)
        }
    }
}

@Composable
private fun EditorParts.Beside(isMaterialOpen: Boolean) {
    Row(Modifier.fillMaxSize()) {
        canvas(Modifier.weight(1f).fillMaxHeight())
        ControlColumn(isMaterialOpen, Modifier.width(ControlsWidth))
    }
}

@Composable
private fun EditorParts.Wide() {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val materialWidth = if (maxWidth >= RoomyWidth) 360.dp else 320.dp
        Column(Modifier.fillMaxSize()) {
            topBar(Modifier)
            Row(Modifier.weight(1f)) {
                CanvasAndTools(Modifier.weight(1f), toolsMargin = Spacing.lg)
                material(Modifier.width(materialWidth).fillMaxHeight().padding(end = Spacing.lg, bottom = Spacing.lg), true)
            }
        }
    }
}

@Composable
private fun EditorParts.HalfWide() {
    Column(Modifier.fillMaxSize()) {
        topBar(Modifier)
        Row(Modifier.weight(1f)) {
            SlidesAndTools(Modifier.weight(1f), hasMaterialBeside = true, isMaterialOpen = false)
            material(Modifier.weight(1f).fillMaxHeight().padding(end = Spacing.sm, bottom = Spacing.sm), true)
        }
    }
}

/** The top bar, slides and tools in one column, for panes that hold everything but the canvas. */
@Composable
private fun EditorParts.ControlColumn(
    isMaterialOpen: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        topBar(Modifier)
        SlidesAndTools(Modifier.weight(1f), hasMaterialBeside = false, isMaterialOpen)
    }
}

/** The canvas, its slides and the tools, sharing the height so none of it is left over. */
@Composable
private fun EditorParts.CanvasAndTools(
    modifier: Modifier = Modifier,
    hasMaterialBeside: Boolean = true,
    materialHeight: Dp = 0.dp,
    toolsMargin: Dp = Spacing.sm,
) {
    CanvasColumn(
        canvasHeight = canvasHeight,
        canvas = { canvas(Modifier.fillMaxSize()) },
        strip = { strip(Modifier) },
        tools = {
            tools(Modifier.padding(start = toolsMargin, end = toolsMargin, bottom = toolsMargin), hasMaterialBeside, materialHeight)
        },
        modifier = modifier,
    )
}

/** The slides and the tools, for a pane beside or below the canvas. Tools taller than the pane scroll. */
@Composable
private fun EditorParts.SlidesAndTools(
    modifier: Modifier = Modifier,
    hasMaterialBeside: Boolean,
    isMaterialOpen: Boolean,
) {
    BoxWithConstraints(modifier) {
        val height = maxHeight - Spacing.sm
        CanvasColumn(
            canvasHeight = null,
            canvas = {},
            strip = { strip(Modifier) },
            tools = {
                Box(if (isMaterialOpen) Modifier else Modifier.verticalScroll(rememberScrollState())) {
                    tools(Modifier.padding(start = Spacing.sm, end = Spacing.sm, bottom = Spacing.sm), hasMaterialBeside, height)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * A canvas above its strip of slides, with the tools at the bottom edge.
 *
 * The tools take the height they need. The canvas is as tall as a slide across the whole width, and the strip
 * grows into what is left, up to [SlideStripHeights]. Anything beyond that is shared out evenly above and below
 * the slide and under the strip, so no single gap stands out. Where there is no canvas, the strip sits in the
 * middle of the space above the tools.
 *
 * @param canvasHeight how tall the canvas has to be to show a slide across a width, or null without a canvas
 */
@Composable
internal fun CanvasColumn(
    canvasHeight: ((Dp) -> Dp)?,
    canvas: @Composable () -> Unit,
    strip: @Composable () -> Unit,
    tools: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(contents = listOf(canvas, strip, tools), modifier = modifier) { (canvasContent, stripContent, toolsContent), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val toolsShown = toolsContent.map { it.measure(loose) }
        val room = (height - toolsShown.maxHeight()).coerceAtLeast(0)

        val wanted = canvasHeight?.invoke(width.toDp())?.roundToPx() ?: 0
        val gap = Spacing.sm.roundToPx()
        val stripRoom =
            (room - wanted - gap)
                .coerceIn(SlideStripHeights.start.roundToPx(), SlideStripHeights.endInclusive.roundToPx())
                .coerceAtMost(room)
        val stripShown = stripContent.map { it.measure(loose.copy(maxHeight = stripRoom)) }
        val stripHeight = stripShown.maxHeight()
        // The gap comes and goes with the strip, so nothing jumps when the strip is hidden.
        val visible = if (stripRoom == 0) 0f else stripHeight.toFloat() / stripRoom
        val spare = (room - wanted - gap - stripHeight).coerceAtLeast(0)
        val belowStrip = ((gap + spare / 3) * visible).roundToInt()
        val canvasRoom = (room - stripHeight - belowStrip).coerceAtLeast(0)
        val canvasShown = canvasContent.map { it.measure(Constraints.fixed(width, canvasRoom)) }
        val stripTop = if (canvasHeight == null) (room - stripHeight) / 2 else canvasRoom

        layout(width, height) {
            canvasShown.forEach { it.placeRelative(0, 0) }
            stripShown.forEach { it.placeRelative((width - it.width) / 2, stripTop) }
            toolsShown.forEach { it.placeRelative((width - it.width) / 2, height - it.height) }
        }
    }
}

private fun List<Placeable>.maxHeight(): Int = maxOfOrNull { it.height } ?: 0

/** How the editor's parts share the window. */
private enum class EditorArrangement {
    /** Everything above each other: phones and small tablets held upright. */
    STACKED,

    /** The canvas beside its controls: phones held sideways. */
    BESIDE,

    /** The canvas with its controls, and what can go on it always open at the side. */
    WIDE,

    /** Only the controls, below a canvas that has the other half of the screen. */
    HALF,

    /** [HALF] with room for what can go on the canvas beside the controls. */
    HALF_WIDE,
}

private val ControlsWidth = 380.dp
private val RoomForTwo = 720.dp
private val WideWidth = 840.dp
private val RoomyWidth = 1200.dp
private val TallHeight = 480.dp

/** How much of a phone's height the photos and words to add take. */
private const val MATERIAL_SHARE = 0.46f
