package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.adaptive.FoldableBookPaneInfo
import app.logdate.ui.adaptive.FoldableTabletopLayout

/**
 * Keeps the slide in view in one half of a folded device and the controls in the other, so nothing lies on the fold.
 *
 * Each part gets the parts of the window to stay out of. The way back goes with the canvas, which has the window's top
 * start corner folded or not.
 *
 * @param canvas the slides, told whether their half is wider than tall
 * @param whole both together, for a window without a fold
 */
@Composable
internal fun FoldedHalves(
    canvas: @Composable (isWiderThanTall: Boolean, WindowInsets) -> Unit,
    controls: @Composable (WindowInsets) -> Unit,
    modifier: Modifier = Modifier,
    whole: @Composable BoxWithConstraintsScope.(WindowInsets) -> Unit,
) {
    val insets = WindowInsets.safeDrawing
    FoldableTabletopLayout(
        modifier = modifier.fillMaxSize(),
        topPane = { half -> canvas(half.width > half.height, insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)) },
        bottomPane = { controls(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)) },
        standardContent = {
            BookHalves(
                canvas = { half, room -> canvas(half.width > half.height, room) },
                controls = { controls(insets.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)) },
                insets = insets,
                whole = whole,
            )
        },
    )
}

/**
 * The two halves of a device folded like a book, with the [canvas] running on under the [controls] to the window's far
 * edge. It gets the parts of the window to stay out of, which the other half is one of.
 */
@Composable
internal fun BookHalves(
    canvas: @Composable (FoldableBookPaneInfo, WindowInsets) -> Unit,
    controls: @Composable () -> Unit,
    insets: WindowInsets,
    whole: @Composable BoxWithConstraintsScope.(WindowInsets) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val window = maxWidth
    FoldableBookLayout(
        startPane = { half ->
            val other = window - half.width
            val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
            val covered = if (isLtr) WindowInsets(right = other) else WindowInsets(left = other)
            Box(
                Modifier.reachesPast(other),
            ) { canvas(half, insets.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical).add(covered)) }
        },
        endPane = { controls() },
        standardContent = { BoxWithConstraints(Modifier.fillMaxSize()) { whole(insets) } },
    )
}

/** Makes this [by] wider than the space it is given, over the end of it. */
private fun Modifier.reachesPast(by: Dp): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth + by.roundToPx(), constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeRelative(0, 0) }
    }
