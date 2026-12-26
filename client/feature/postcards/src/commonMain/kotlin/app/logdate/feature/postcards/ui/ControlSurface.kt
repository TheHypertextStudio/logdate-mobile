package app.logdate.feature.postcards.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.motion.ContentSwap

/** How a floating surface looks while it holds one thing. */
internal class SurfaceLook(
    val color: Color,
    val contentColor: Color,
    val corner: Dp,
)

/** The look of a panel with an open tool's controls. */
@Composable
internal fun panelLook(): SurfaceLook =
    SurfaceLook(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.colorScheme.onSurface, PanelCorner)

/**
 * One floating surface that becomes whatever it holds next: a toolbar grows into a panel and shrinks back.
 *
 * The surface itself never fades or swaps. It glides to the size, corners and color of the next thing while what is on
 * it fades over, so nothing is ever see-through over the canvas or loses its shadow on the way.
 *
 * @param contentKey what counts as something else. The rest changes in place.
 * @param look how the surface looks around each thing
 * @param change what happens to it when another screen takes over
 */
@Composable
internal fun <S> ControlSurface(
    state: S,
    contentKey: (S) -> Any?,
    look: @Composable (S) -> SurfaceLook,
    change: SurfaceChange,
    modifier: Modifier = Modifier,
    content: @Composable (S) -> Unit,
) {
    val next = look(state)
    val colors = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val color by animateColorAsState(next.color, colors)
    val contentColor by animateColorAsState(next.contentColor, colors)
    val corner by animateDpAsState(next.corner, MaterialTheme.motionScheme.defaultEffectsSpec())
    Surface(
        modifier = modifier.changesWithScreen(change),
        shape = RoundedCornerShape(corner),
        color = color,
        contentColor = contentColor,
        shadowElevation = PanelElevation,
    ) {
        ContentSwap(state, Modifier.keepsSizeWhileChanging(change), Alignment.TopCenter, contentKey = contentKey) { shown ->
            content(shown)
        }
    }
}

/** A panel that floats over the canvas and always holds the same thing. */
@Composable
internal fun PanelSurface(
    change: SurfaceChange,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val look = panelLook()
    Surface(
        modifier = modifier.changesWithScreen(change),
        shape = RoundedCornerShape(look.corner),
        color = look.color,
        contentColor = look.contentColor,
        shadowElevation = PanelElevation,
    ) {
        Box(Modifier.keepsSizeWhileChanging(change), propagateMinConstraints = true) { content() }
    }
}

/** How far panels float over the canvas, like the toolbars. */
internal val PanelElevation = 3.dp

/** Material's extra large corner, as a number so that it can grow and shrink. */
private val PanelCorner = 28.dp
