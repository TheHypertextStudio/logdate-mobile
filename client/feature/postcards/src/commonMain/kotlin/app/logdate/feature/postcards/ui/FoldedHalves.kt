package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.adaptive.FoldableTabletopLayout

/**
 * Keeps a finished canvas in one half of a folded device and its controls in the other, so nothing lies on the fold.
 *
 * Each part gets the parts of the window to stay out of. The way back goes with the canvas, which has the window's top
 * start corner folded or not.
 *
 * @param whole both together, for a window without a fold
 */
@Composable
internal fun FoldedHalves(
    canvas: @Composable BoxWithConstraintsScope.(WindowInsets) -> Unit,
    controls: @Composable (WindowInsets) -> Unit,
    modifier: Modifier = Modifier,
    whole: @Composable BoxWithConstraintsScope.(WindowInsets) -> Unit,
) {
    val insets = WindowInsets.safeDrawing
    FoldableTabletopLayout(
        modifier = modifier.fillMaxSize(),
        topPane = {
            BoxWithConstraints(Modifier.fillMaxSize()) { canvas(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)) }
        },
        bottomPane = { controls(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)) },
        standardContent = {
            FoldableBookLayout(
                startPane = {
                    BoxWithConstraints(Modifier.fillMaxSize()) { canvas(insets.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)) }
                },
                endPane = { controls(insets.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)) },
                standardContent = { BoxWithConstraints(Modifier.fillMaxSize()) { whole(insets) } },
            )
        },
    )
}
