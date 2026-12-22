package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing

/**
 * The pieces of the editor, placed by [EditorLayout].
 *
 * @param material the photos and words to add; true when it is always open, so it has no close button
 * @param tools the current tools; true leaves out the button for material that is already beside them, and the
 * last value is how tall material may get when the tools open it themselves
 */
internal class EditorParts(
    val topBar: @Composable (Modifier) -> Unit,
    val canvas: @Composable (Modifier) -> Unit,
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
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        parts.canvas(Modifier.weight(1f))
                        parts.strip(Modifier.padding(bottom = Spacing.lg))
                    }
                },
                endPane = {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        parts.topBar(Modifier)
                        parts.material(Modifier.weight(1f).fillMaxWidth().padding(horizontal = Spacing.sm), true)
                        parts.tools(Modifier.padding(Spacing.sm), true, 0.dp)
                    }
                },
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
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            topBar(Modifier)
            canvas(Modifier.weight(1f))
            strip(Modifier.padding(bottom = Spacing.sm))
            tools(Modifier.padding(start = Spacing.sm, end = Spacing.sm, bottom = Spacing.sm), false, height * MATERIAL_SHARE)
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
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    canvas(Modifier.weight(1f))
                    strip(Modifier.padding(bottom = Spacing.sm))
                    tools(Modifier.padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg), true, 0.dp)
                }
                material(Modifier.width(materialWidth).fillMaxHeight().padding(end = Spacing.lg, bottom = Spacing.lg), true)
            }
        }
    }
}

@Composable
private fun EditorParts.HalfWide() {
    Column(Modifier.fillMaxSize()) {
        topBar(Modifier)
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                strip(Modifier)
                tools(Modifier, true, 0.dp)
            }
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
    BoxWithConstraints(modifier.fillMaxSize()) {
        val height = maxHeight - TopBarHeight
        Column(Modifier.fillMaxSize()) {
            topBar(Modifier)
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = Spacing.sm).then(
                    if (isMaterialOpen) Modifier else Modifier.verticalScroll(rememberScrollState()),
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                strip(Modifier)
                tools(Modifier, false, height)
            }
        }
    }
}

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

private val TopBarHeight = 64.dp
private val ControlsWidth = 380.dp
private val RoomForTwo = 720.dp
private val WideWidth = 840.dp
private val RoomyWidth = 1200.dp
private val TallHeight = 480.dp

/** How much of a phone's height the photos and words to add take. */
private const val MATERIAL_SHARE = 0.46f
