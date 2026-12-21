package app.logdate.feature.rewind.ui

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.logdate.ui.LocalNavAnimatedVisibilityScope
import app.logdate.ui.LocalSharedTransitionScope
import app.logdate.ui.platform.rememberSystemReduceMotion
import kotlin.uuid.Uuid

/**
 * Ties a Rewind scene card in the overview to the opened story screen, so on a phone the card
 * grows into the story stack and shrinks back on Back. Reduce motion swaps the two without the
 * growth.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.rewindSceneBounds(rewindId: Uuid): Modifier {
    val scope = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavAnimatedVisibilityScope.current ?: return this
    val reduceMotion = rememberSystemReduceMotion().value
    return with(scope) {
        this@rewindSceneBounds.sharedBounds(
            rememberSharedContentState(rewindSceneKey(rewindId)),
            visibility,
            boundsTransform =
                BoundsTransform { _, _ ->
                    if (reduceMotion) snap() else tween(REWIND_BOUNDS_MILLIS, easing = FastOutSlowInEasing)
                },
        )
    }
}

/** The shared-element key for one Rewind, shared between the overview card and the detail screen. */
fun rewindSceneKey(rewindId: Uuid): String = "rewind-scene-$rewindId"

private const val REWIND_BOUNDS_MILLIS = 350
