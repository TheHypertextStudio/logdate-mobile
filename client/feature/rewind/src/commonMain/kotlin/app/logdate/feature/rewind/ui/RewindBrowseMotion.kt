@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.logdate.feature.rewind.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import app.logdate.feature.rewind.ui.overview.RewindOverviewPeriod
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.platform.rememberSystemReduceMotion

private class RewindBrowseMotion(
    val sharedTransition: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
)

private val LocalRewindBrowseMotion = staticCompositionLocalOf<RewindBrowseMotion?> { null }

/**
 * Switches between the large covers and the grid. A week on screen in both, marked with [rewindBrowseBounds], moves
 * and resizes from one to the other while the rest fades.
 *
 * [scale] is how large a pull draws the whole pane. It covers the moving weeks too, so a week leaves from exactly
 * where the pull left it.
 */
@Composable
internal fun RewindBrowseSwap(
    showsGrid: Boolean,
    scale: () -> Float,
    modifier: Modifier = Modifier,
    covers: @Composable () -> Unit,
    grid: @Composable () -> Unit,
) {
    // Weeks above or below the pane move out of it, not across the controls.
    SharedTransitionLayout(
        modifier.clipToBounds().graphicsLayer {
            scaleX = scale()
            scaleY = scale()
        },
    ) {
        ContentSwap(showsGrid, Modifier.fillMaxSize()) { shownGrid ->
            val motion = remember(this@SharedTransitionLayout, this) { RewindBrowseMotion(this@SharedTransitionLayout, this) }
            CompositionLocalProvider(LocalRewindBrowseMotion provides motion, content = if (shownGrid) grid else covers)
        }
    }
}

/**
 * Ties a week's large cover to its cover in the grid. Put it on both, with the same [rewindBrowseKey]. With reduce
 * motion, the two only fade.
 */
@Composable
internal fun Modifier.rewindBrowseBounds(key: String?): Modifier {
    val motion = LocalRewindBrowseMotion.current ?: return this
    val reduceMotion by rememberSystemReduceMotion()
    if (key == null || reduceMotion) return this
    val shape = MaterialTheme.shapes.large
    return with(motion.sharedTransition) {
        this@rewindBrowseBounds.sharedBounds(
            rememberSharedContentState(key),
            motion.visibility,
            enter = arrivingRewindEnter,
            exit = leavingRewindExit,
            zIndexInOverlay = motion.visibility.rewindOverlayOrder(),
            boundsTransform = BoundsTransform { _, _ -> tween(REWIND_BOUNDS_MILLIS, easing = FastOutSlowInEasing) },
            // The two covers differ slightly in proportions; cropping keeps the card filled as it changes size.
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.Crop),
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}

/**
 * Names a week the same way in the covers and the grid. A recent week without a saved story has no lasting id, so it
 * goes by its [period].
 */
internal fun rewindBrowseKey(
    rewind: RewindPreviewUiState?,
    period: RewindOverviewPeriod?,
): String? =
    when {
        rewind?.rewindAvailable == true -> "rewind-browse-${rewind.rewindId}"
        period != null -> "rewind-browse-${period.name}"
        else -> null
    }
