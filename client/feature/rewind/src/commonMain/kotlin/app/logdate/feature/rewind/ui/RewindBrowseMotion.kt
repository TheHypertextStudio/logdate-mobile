@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.logdate.feature.rewind.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import app.logdate.feature.rewind.ui.overview.RewindOverviewPeriod
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.platform.rememberSystemReduceMotion

private class RewindBrowseMotion(
    val sharedTransition: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
    val boundsTransform: BoundsTransform,
)

private val LocalRewindBrowseMotion = staticCompositionLocalOf<RewindBrowseMotion?> { null }

/**
 * Switches between the large covers and the grid. A week on screen in both, marked with [rewindBrowseBounds], moves
 * and resizes from one to the other while the rest fades.
 *
 * [coversScale] and [gridScale] are how large each is drawn when the switch starts, so a week leaves from the size it
 * was pulled to.
 */
@Composable
internal fun RewindBrowseSwap(
    showsGrid: Boolean,
    coversScale: () -> Float,
    gridScale: () -> Float,
    modifier: Modifier = Modifier,
    covers: @Composable () -> Unit,
    grid: @Composable () -> Unit,
) {
    var paneSize by remember { mutableStateOf(IntSize.Zero) }
    // The view being left is the one that was pulled.
    val currentScale by rememberUpdatedState(if (showsGrid) coversScale else gridScale)
    val boundsTransform =
        remember {
            BoundsTransform { initial, _ ->
                val center = Offset(paneSize.width / 2f, paneSize.height / 2f)
                val start = initial.scaledAround(center, currentScale())
                keyframes {
                    durationMillis = BROWSE_BOUNDS_MILLIS
                    start at 0 using FastOutSlowInEasing
                }
            }
        }
    // Weeks above or below the pane move out of it, not across the controls.
    SharedTransitionLayout(modifier.clipToBounds().onSizeChanged { paneSize = it }) {
        ContentSwap(showsGrid, Modifier.fillMaxSize()) { shownGrid ->
            val motion =
                remember(this@SharedTransitionLayout, this) { RewindBrowseMotion(this@SharedTransitionLayout, this, boundsTransform) }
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
    val arriving = motion.visibility.transition.targetState == EnterExitState.Visible
    return with(motion.sharedTransition) {
        this@rewindBrowseBounds.sharedBounds(
            rememberSharedContentState(key),
            motion.visibility,
            // The arriving cover fades in over the leaving one, which stays solid below it, so nothing shows through
            // the card. It waits until the card is near its new size, when its own text is close to true size.
            enter = fadeIn(tween(BROWSE_FADE_MILLIS, delayMillis = BROWSE_FADE_DELAY_MILLIS)),
            exit = fadeOut(snap(delayMillis = BROWSE_BOUNDS_MILLIS)),
            zIndexInOverlay = if (arriving) 1f else 0f,
            boundsTransform = motion.boundsTransform,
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

private fun Rect.scaledAround(
    center: Offset,
    scale: Float,
): Rect =
    Rect(
        left = center.x + (left - center.x) * scale,
        top = center.y + (top - center.y) * scale,
        right = center.x + (right - center.x) * scale,
        bottom = center.y + (bottom - center.y) * scale,
    )

private const val BROWSE_BOUNDS_MILLIS = 350
private const val BROWSE_FADE_DELAY_MILLIS = 80
private const val BROWSE_FADE_MILLIS = 120
