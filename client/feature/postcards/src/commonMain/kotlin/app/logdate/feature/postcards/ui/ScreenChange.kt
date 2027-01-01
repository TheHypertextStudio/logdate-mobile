package app.logdate.feature.postcards.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced

/**
 * Where a screen is on its way in or out, for screens that show the same slides.
 *
 * The screen that comes in shows the slides at once, where the one before had them. Only its controls fade in. The
 * screen that leaves stops drawing the slides and fades out over them.
 */
@Stable
internal class ScreenPhase(
    val isLeaving: Boolean = false,
    val controls: () -> Float = { 1f },
    /** How much of the whole screen shows, on its way in and on its way out. */
    val screen: () -> Float = { 1f },
    /** How far the controls that slide are in their place: 0 out of the window, 1 where they belong. */
    val place: () -> Float = { 1f },
    /** What all the screens fill, to tell where the canvas of each one lies in it. */
    val host: () -> LayoutCoordinates? = { null },
    /** What lies behind the slides now, on its way from one screen's to the next. Null where the screen stands alone. */
    val ground: () -> Color? = { null },
    internal val shared: SharedTransitionScope? = null,
    internal val visibility: AnimatedVisibilityScope? = null,
)

internal val LocalScreenPhase = compositionLocalOf { ScreenPhase() }

/** Fades this in and out with the rest of the screen's controls. It fills the window, so nothing is cut off. */
@Composable
internal fun Modifier.fadesWithControls(): Modifier {
    val phase = LocalScreenPhase.current
    return graphicsLayer { alpha = phase.controls() }
}

/** Moves this to where the next screen shows it, instead of fading it out in one place and in at another. */
@Composable
internal fun Modifier.staysAcrossScreens(key: String): Modifier {
    val phase = LocalScreenPhase.current
    val shared = phase.shared ?: return this
    val visibility = phase.visibility ?: return this
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Rect>()
    return with(shared) {
        this@staysAcrossScreens.sharedElement(rememberSharedContentState(key), visibility, { _, _ -> spec }, zIndexInOverlay = SLIDES)
    }
}

/**
 * Goes from one screen to another around the same slides.
 *
 * @param isDark whether [screen] shows the slides on a dark ground
 * @param contentKey what makes it another screen. The rest changes in place.
 */
@Composable
internal fun <S> ScreensAroundSlides(
    screen: S,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    contentKey: (S) -> Any? = { it },
    content: @Composable (S) -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val ground by animateColorAsState(if (isDark) palette.scrim else palette.surfaceContainer, motion.defaultEffectsSpec())
    val host = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val depths = remember { mutableMapOf<Any?, Float>() }
    val key = contentKey(screen)
    // A screen that comes in lies under every one that is still on its way out.
    val depth = remember(key) { ((depths.values.minOrNull() ?: 0f) - 1f).also { depths[key] = it } }
    SharedTransitionLayout(modifier.fillMaxSize().onPlaced { host[0] = it }.drawBehind { drawRect(ground) }) {
        CompositionLocalProvider(LocalContentColor provides palette.onSurface) {
            AnimatedContent(
                targetState = screen,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    ContentTransform(
                        EnterTransition.None,
                        fadeOut(motion.defaultEffectsSpec()),
                        targetContentZIndex = depth,
                        sizeTransform = null,
                    )
                },
                contentKey = contentKey,
                label = "Screens around slides",
            ) { shown ->
                val controls by transition.animateFloat({ motion.defaultEffectsSpec() }, "Controls") {
                    if (it == EnterExitState.PreEnter) 0f else 1f
                }
                val whole by transition.animateFloat({ motion.defaultEffectsSpec() }, "Screen") {
                    if (it == EnterExitState.Visible) 1f else 0f
                }
                val place by transition.animateFloat({ motion.defaultSpatialSpec() }, "Place") {
                    if (it == EnterExitState.Visible) 1f else 0f
                }
                val isLeaving = transition.targetState == EnterExitState.PostExit
                val phase =
                    remember(
                        isLeaving,
                    ) {
                        ScreenPhase(
                            isLeaving,
                            { controls },
                            { whole },
                            { place },
                            { host[0] },
                            { ground },
                            this@SharedTransitionLayout,
                            this,
                        )
                    }
                CompositionLocalProvider(LocalScreenPhase provides phase) { content(shown) }
            }
        }
    }
}

/** Keeps [viewport] in step with this canvas: its size, and where it lies among the screens that share the slides. */
internal fun Modifier.holdsSlides(
    viewport: CanvasViewportState,
    isHeld: Boolean,
    phase: ScreenPhase,
    rest: () -> ViewportPosition,
): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val size = Size(placeable.width.toFloat(), placeable.height.toFloat())
        if (!phase.isLeaving) viewport.resize(size, isHeld) { rest() }
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }.onPlaced { canvas ->
        val host = phase.host()?.takeIf { it.isAttached }
        if (!phase.isLeaving && host != null) viewport.slides.moveOrigin(host.localPositionOf(canvas, Offset.Zero))
    }

/** Keeps the slide in view where it belongs, moving there as slides, controls and the keyboard come and go. */
@Composable
internal fun FollowSlides(
    viewport: CanvasViewportState,
    isHeld: Boolean,
    rest: () -> ViewportPosition,
) {
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val phase by rememberUpdatedState(LocalScreenPhase.current)
    val held by rememberUpdatedState(isHeld)
    val latest by rememberUpdatedState(rest)
    LaunchedEffect(viewport, spec) {
        viewport.slides.follow(spec) {
            if (phase.isLeaving || held || viewport.isZoomed || viewport.size.isEmpty()) null else latest()
        }
    }
}
