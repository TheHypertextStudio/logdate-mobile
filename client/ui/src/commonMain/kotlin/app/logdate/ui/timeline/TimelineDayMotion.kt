package app.logdate.ui.timeline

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
import kotlinx.datetime.LocalDate

/**
 * Ties a day in the timeline to the opened day, so on a phone the day grows into its full page
 * and shrinks back on Back. Where the opened day sits beside the timeline, both stay on screen and
 * nothing moves. Reduce motion swaps the two without the growth.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.timelineDayBounds(date: LocalDate): Modifier {
    val scope = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavAnimatedVisibilityScope.current ?: return this
    val reduceMotion = rememberSystemReduceMotion().value
    return with(scope) {
        this@timelineDayBounds.sharedBounds(
            rememberSharedContentState(timelineDayKey(date)),
            visibility,
            boundsTransform =
                BoundsTransform { _, _ ->
                    if (reduceMotion) snap() else tween(DAY_BOUNDS_MILLIS, easing = FastOutSlowInEasing)
                },
        )
    }
}

/** The shared-element key for one day, the same in the timeline and in the opened day. */
fun timelineDayKey(date: LocalDate): String = "timeline-day-$date"

private const val DAY_BOUNDS_MILLIS = 350
