@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.logdate.feature.rewind.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import app.logdate.ui.LocalNavAnimatedVisibilityScope
import app.logdate.ui.LocalSharedTransitionScope
import app.logdate.ui.platform.rememberSystemReduceMotion
import kotlin.uuid.Uuid

/** Which end of the move between a cover and its story a surface is. */
internal enum class RewindSceneEnd(
    val cornerRadius: Dp,
    val otherCornerRadius: Dp,
) {
    Cover(cornerRadius = REWIND_COVER_CORNER, otherCornerRadius = 0.dp),
    Story(cornerRadius = 0.dp, otherCornerRadius = REWIND_COVER_CORNER),
}

/** The corners of a large cover. */
internal val REWIND_COVER_CORNER = 28.dp

/**
 * Ties a Rewind cover in the overview to the opened story screen, so on a phone the cover grows into the story and
 * shrinks back on Back, its corners straightening on the way. Reduce motion swaps the two without the growth.
 */
@Composable
internal fun Modifier.rewindSceneBounds(
    rewindId: Uuid,
    end: RewindSceneEnd,
): Modifier {
    val scope = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavAnimatedVisibilityScope.current ?: return this
    val reduceMotion = rememberSystemReduceMotion().value
    val cornerRadius =
        visibility.transition.animateDp({ tween(REWIND_BOUNDS_MILLIS, easing = FastOutSlowInEasing) }) { state ->
            if (state == EnterExitState.Visible) end.cornerRadius else end.otherCornerRadius
        }
    val shape = remember(cornerRadius) { MovingCornerShape(cornerRadius) }
    return with(scope) {
        this@rewindSceneBounds.sharedBounds(
            rememberSharedContentState(rewindSceneKey(rewindId)),
            visibility,
            enter = if (reduceMotion) fadeIn() else arrivingRewindEnter,
            exit = if (reduceMotion) fadeOut() else leavingRewindExit,
            zIndexInOverlay = visibility.rewindOverlayOrder(),
            boundsTransform =
                BoundsTransform { _, _ ->
                    if (reduceMotion) snap() else tween(REWIND_BOUNDS_MILLIS, easing = FastOutSlowInEasing)
                },
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}

/** The Rewind whose title the story is showing on its first panel, or null anywhere else. */
internal val LocalRewindSceneTitle = staticCompositionLocalOf<Uuid?> { null }

/** Carries a Rewind's title from its cover to the first panel of its story, and back. */
@Composable
internal fun Modifier.rewindSceneTitle(rewindId: Uuid?): Modifier {
    val scope = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavAnimatedVisibilityScope.current ?: return this
    val reduceMotion = rememberSystemReduceMotion().value
    if (rewindId == null || reduceMotion) return this
    return with(scope) {
        this@rewindSceneTitle
            .withoutTravelRoom()
            .sharedBounds(
                rememberSharedContentState("${rewindSceneKey(rewindId)}-title"),
                visibility,
                enter = arrivingRewindTextEnter,
                exit = leavingRewindTextExit,
                zIndexInOverlay = REWIND_TEXT_LAYER + visibility.rewindOverlayOrder(),
                boundsTransform = BoundsTransform { _, _ -> tween(REWIND_BOUNDS_MILLIS, easing = FastOutSlowInEasing) },
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
                clipInOverlayDuringTransition = UnclippedText,
            ).padding(bottom = TextTravelRoom)
    }
}

/** The shared-element key for one Rewind, shared between the overview card and the detail screen. */
fun rewindSceneKey(rewindId: Uuid): String = "rewind-scene-$rewindId"

/** Rounded corners whose radius is read as they are drawn, so moving them doesn't recompose the card. */
private class MovingCornerShape(
    private val radius: State<Dp>,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ) = RoundedCornerShape(radius.value).createOutline(size, layoutDirection, density)
}

/** How long a cover takes to move into its story or its place in the grid. */
internal const val REWIND_BOUNDS_MILLIS = 350

/**
 * The arriving side of a move fades in over the leaving side, which stays solid below it, so nothing shows through
 * the card. It waits until the card is near its new size, when its own text is close to true size.
 */
internal val arrivingRewindEnter: EnterTransition = fadeIn(tween(durationMillis = 120, delayMillis = 80))

/** Holds the leaving side solid until the arriving side covers it. */
internal val leavingRewindExit: ExitTransition = fadeOut(snap(delayMillis = 200))

/** Words trade places while they travel. Holding both solid would draw them twice, since they wrap differently. */
internal val arrivingRewindTextEnter: EnterTransition = fadeIn(tween(durationMillis = 120, delayMillis = 80))
internal val leavingRewindTextExit: ExitTransition = fadeOut(tween(durationMillis = 120, delayMillis = 80))

/** Draws a card's photo above the card, and its words above both. */
internal const val REWIND_PHOTO_LAYER = 2f
internal const val REWIND_TEXT_LAYER = 4f

/** Lets words show whole while they travel. They can take more lines at one end than their space at the other has. */
internal object UnclippedText : SharedTransitionScope.OverlayClip {
    override fun getClipPath(
        sharedContentState: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path? = null
}

/**
 * Empty space below moving words. Fading words are cut off at the edge of their shared bounds, and one end of a move can
 * wrap onto more lines than the other end has space for.
 */
internal val TextTravelRoom = 48.dp

/** Keeps [TextTravelRoom] out of the layout around moving words, so they take the space the words alone need. */
internal fun Modifier.withoutTravelRoom(): Modifier =
    layout { measurable, constraints ->
        val room = TextTravelRoom.roundToPx()
        val words = measurable.measure(constraints.offset(vertical = room))
        layout(words.width, (words.height - room).coerceAtLeast(0)) { words.place(0, 0) }
    }

/** Draws the arriving side of a move above the leaving side. */
@Composable
internal fun AnimatedVisibilityScope.rewindOverlayOrder(): Float = if (transition.targetState == EnterExitState.Visible) 1f else 0f
