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
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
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
 * motion, the two only fade. [rewind] is the week's saved story, if it has one, and newer weeks pass over older ones.
 */
@Composable
internal fun Modifier.rewindBrowseBounds(
    key: String?,
    rewind: RewindPreviewUiState?,
): Modifier {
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
            zIndexInOverlay = rewind.overlayLayer() + motion.visibility.rewindOverlayOrder(),
            boundsTransform = BoundsTransform { _, _ -> tween(REWIND_BOUNDS_MILLIS, easing = FastOutSlowInEasing) },
            // The two covers differ slightly in proportions; cropping keeps the card filled as it changes size.
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.Crop),
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}

/** A piece of a week that its large cover and its cover in the grid both show. */
internal enum class RewindCoverPart { Title, Dates, Photo, Words }

/**
 * Carries one [part] of a week between its large cover and its cover in the grid, so its words and photo travel on
 * their own instead of fading with the card. A part only one of the two shows fades with it.
 */
@Composable
internal fun Modifier.rewindBrowsePart(
    rewind: RewindPreviewUiState?,
    part: RewindCoverPart,
): Modifier {
    val motion = LocalRewindBrowseMotion.current ?: return this
    val reduceMotion by rememberSystemReduceMotion()
    if (rewind?.rewindAvailable != true || reduceMotion) return this
    val isPhoto = part == RewindCoverPart.Photo
    val layer = if (isPhoto) REWIND_PHOTO_LAYER else REWIND_TEXT_LAYER
    return with(motion.sharedTransition) {
        this@rewindBrowsePart
            .then(if (isPhoto) Modifier else Modifier.withoutTravelRoom())
            .sharedBounds(
                rememberSharedContentState("rewind-browse-${rewind.rewindId}-${part.name}"),
                motion.visibility,
                enter = if (isPhoto) arrivingRewindEnter else arrivingRewindTextEnter,
                exit = if (isPhoto) leavingRewindExit else leavingRewindTextExit,
                zIndexInOverlay = rewind.overlayLayer() + layer + motion.visibility.rewindOverlayOrder(),
                boundsTransform = BoundsTransform { _, _ -> tween(REWIND_BOUNDS_MILLIS, easing = FastOutSlowInEasing) },
                resizeMode =
                    if (isPhoto) {
                        SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.Crop)
                    } else {
                        SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopStart)
                    },
                clipInOverlayDuringTransition = if (isPhoto) OverlayClip(MaterialTheme.shapes.large) else UnclippedText,
            ).padding(bottom = if (isPhoto) 0.dp else TextTravelRoom)
    }
}

/** Keeps a week's words and photo above its own card but below the card of a newer week it passes. */
private fun RewindPreviewUiState?.overlayLayer(): Float = if (this?.rewindAvailable == true) start.toEpochDays() * LAYERS_PER_WEEK else 0f

/** A card, its photo and its words, each once for the leaving side and once for the arriving side. */
private const val LAYERS_PER_WEEK = 6f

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
