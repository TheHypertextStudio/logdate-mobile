package app.logdate.ui.common.transitions

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.logdate.ui.LocalNavAnimatedVisibilityScope
import app.logdate.ui.LocalSharedTransitionScope
import app.logdate.ui.platform.rememberSystemReduceMotion

/**
 * Ties an item to the page it opens, so on a phone the item grows into the page and shrinks back on
 * Back. Put it on both, with the same key from [TransitionKeys]. On the page, wrap the loading state
 * too, so the item grows before the page has read its content.
 *
 * Pass [remeasureToBounds] = true for entry cards and viewers whose internal text or media should
 * reflow to the animated bounds instead of scaling bitmap-style.
 *
 * Where the page sits beside the list, both stay on screen and nothing moves. Reduce motion swaps
 * the two without the growth.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.openedPageBounds(
    key: String,
    remeasureToBounds: Boolean = false,
): Modifier {
    val scope = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavAnimatedVisibilityScope.current ?: return this
    val reduceMotion = rememberSystemReduceMotion().value
    val boundsTransform =
        BoundsTransform { _, _ ->
            if (reduceMotion) snap() else tween(PAGE_BOUNDS_MILLIS, easing = FastOutSlowInEasing)
        }
    return with(scope) {
        if (remeasureToBounds) {
            this@openedPageBounds.sharedBounds(
                rememberSharedContentState(key),
                visibility,
                boundsTransform = boundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            )
        } else {
            this@openedPageBounds.sharedBounds(
                rememberSharedContentState(key),
                visibility,
                boundsTransform = boundsTransform,
            )
        }
    }
}

private const val PAGE_BOUNDS_MILLIS = 350
