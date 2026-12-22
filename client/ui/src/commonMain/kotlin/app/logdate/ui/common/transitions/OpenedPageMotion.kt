package app.logdate.ui.common.transitions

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

/**
 * Ties an item to the page it opens, so on a phone the item grows into the page and shrinks back on
 * Back. Put it on both, with the same key from [TransitionKeys]. On the page, wrap the loading state
 * too, so the item grows before the page has read its content.
 *
 * Where the page sits beside the list, both stay on screen and nothing moves. Reduce motion swaps
 * the two without the growth.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.openedPageBounds(key: String): Modifier {
    val scope = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavAnimatedVisibilityScope.current ?: return this
    val reduceMotion = rememberSystemReduceMotion().value
    return with(scope) {
        this@openedPageBounds.sharedBounds(
            rememberSharedContentState(key),
            visibility,
            boundsTransform =
                BoundsTransform { _, _ ->
                    if (reduceMotion) snap() else tween(PAGE_BOUNDS_MILLIS, easing = FastOutSlowInEasing)
                },
        )
    }
}

private const val PAGE_BOUNDS_MILLIS = 350
