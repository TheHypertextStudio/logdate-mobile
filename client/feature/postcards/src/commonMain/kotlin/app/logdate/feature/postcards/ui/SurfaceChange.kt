package app.logdate.feature.postcards.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.RemeasureToBounds
import androidx.compose.animation.core.snap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import app.logdate.ui.platform.rememberSystemReduceMotion

/** The edge of the window a floating surface comes from and leaves by. */
internal enum class SurfaceEdge(
    /** Where what is on the surface stays while the surface around it grows or shrinks. */
    val hold: Alignment,
) {
    START(Alignment.TopStart),
    END(Alignment.TopEnd),
    BOTTOM(Alignment.TopCenter),
}

/**
 * What happens to a floating surface when another screen takes the place of its own.
 *
 * Surfaces never fade in or out on their own. One that becomes the main surface of the next screen moves there and takes
 * its size. Any other slides out over [edge], and one that is new slides in from there.
 *
 * @param isMain whether this is what the main surface of the other screen turns into. A screen has at most one.
 * @param isOnTop whether it fades over the other screen's main surface on the way, which stays solid under it
 */
internal data class SurfaceChange(
    val edge: SurfaceEdge,
    val isMain: Boolean = false,
    val isOnTop: Boolean = true,
)

/** Carries a floating surface from one screen to the next, as [change] says. Goes after its size and before the surface. */
@Composable
internal fun Modifier.changesWithScreen(change: SurfaceChange): Modifier {
    val phase = LocalScreenPhase.current
    val shared = phase.shared ?: return this
    val visibility = phase.visibility ?: return this
    val reduceMotion by rememberSystemReduceMotion()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Rect>()
    val direction = LocalLayoutDirection.current
    val spec = if (reduceMotion) snap() else spatial
    return with(shared) {
        val state = rememberSharedContentState(if (change.isMain) MAIN_SURFACE else change.edge)
        // Over the rest of its screen, which fades, so that this can slide without fading.
        val slides = { visibility.transition.run { currentState != targetState } && !state.isMatchFound && !reduceMotion }
        this@changesWithScreen
            .renderInSharedTransitionScopeOverlay(zIndexInOverlay = ABOVE_SLIDES, renderInOverlay = slides)
            .graphicsLayer {
                if (!slides()) return@graphicsLayer
                val away = 1f - phase.place()
                val side = if (direction == LayoutDirection.Ltr) 1f else -1f
                when (change.edge) {
                    SurfaceEdge.START -> translationX = -side * away * (size.width + EdgeRoom.toPx())
                    SurfaceEdge.END -> translationX = side * away * (size.width + EdgeRoom.toPx())
                    SurfaceEdge.BOTTOM -> translationY = away * (size.height + EdgeRoom.toPx())
                }
            }.sharedBounds(
                sharedContentState = state,
                animatedVisibilityScope = visibility,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                boundsTransform = { _, _ -> spec },
                resizeMode = RemeasureToBounds,
                zIndexInOverlay = if (change.isOnTop) ABOVE_SLIDES else UNDER_SLIDES,
            ).graphicsLayer { alpha = if (change.isOnTop && state.isMatchFound && isTransitionActive) phase.screen() else 1f }
    }
}

/**
 * Keeps what is on a surface at its full size while the surface around it changes into another.
 * Otherwise it would be laid out again on every frame for less room than it is made for.
 */
@Composable
internal fun Modifier.keepsSizeWhileChanging(change: SurfaceChange): Modifier {
    val shared = LocalScreenPhase.current.shared ?: return this
    return layout { measurable, constraints ->
        if (isLookingAhead || !shared.isTransitionActive) {
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        } else {
            val placeable = measurable.measure(Constraints())
            val size = IntSize(constraints.constrainWidth(placeable.width), constraints.constrainHeight(placeable.height))
            layout(size.width, size.height) {
                placeable.place(change.edge.hold.align(IntSize(placeable.width, placeable.height), size, layoutDirection))
            }
        }
    }.skipsToFinalSize(shared)
}

private fun Modifier.skipsToFinalSize(shared: SharedTransitionScope): Modifier =
    with(shared) {
        this@skipsToFinalSize.skipToLookaheadSize()
    }

private const val MAIN_SURFACE = "Main surface"

/** What lies over what while it moves: a solid main surface, the small slides, and the surfaces that fade or slide away. */
private const val UNDER_SLIDES = -0.5f
internal const val SLIDES = 0.5f
private const val ABOVE_SLIDES = 1f

/** More than the room between a surface and the edge of the window, with its shadow. */
private val EdgeRoom = 96.dp
