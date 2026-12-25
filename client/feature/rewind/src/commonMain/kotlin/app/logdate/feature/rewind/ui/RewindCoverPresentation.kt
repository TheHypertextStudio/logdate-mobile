package app.logdate.feature.rewind.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/** The widest a Rewind cover may be, as width over height. */
internal const val WIDEST_REWIND_COVER = 3f / 4f

/** The narrowest a Rewind cover may be, as width over height. */
internal const val NARROWEST_REWIND_COVER = 9f / 16f

/** The largest cover inside [available] that stays upright, however wide or tall the space is. */
internal fun rewindCoverSize(available: DpSize): DpSize {
    val width = available.width.coerceAtMost(available.height * WIDEST_REWIND_COVER)
    return DpSize(width, available.height.coerceAtMost(width / NARROWEST_REWIND_COVER))
}

/** Applies [rewindCoverSize] to the space offered, so no container can stretch a cover. */
internal fun Modifier.rewindCoverProportions(): Modifier =
    layout { measurable, constraints ->
        val offeredWidth = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else Float.POSITIVE_INFINITY
        val offeredHeight = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() else Float.POSITIVE_INFINITY
        val width = minOf(offeredWidth, offeredHeight * WIDEST_REWIND_COVER)
        val height = minOf(offeredHeight, width / NARROWEST_REWIND_COVER)
        val placeable = measurable.measure(Constraints.fixed(width.roundToInt(), height.roundToInt()))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/** True when a cover is too small for its scene of separate memories, and draws one memory instead. */
internal fun DpSize.isSmallRewindCover(): Boolean = width < 240.dp || height < 360.dp

/** Size of the cover for a week with no story yet. */
internal fun pendingRewindCoverSize(pane: DpSize): DpSize {
    val width = (pane.width - 48.dp).coerceIn(1.dp, 520.dp)
    val height = (width * 1.4f).coerceAtMost(pane.height * .74f).coerceAtLeast(320.dp)
    return DpSize(width.coerceAtMost(height * WIDEST_REWIND_COVER), height)
}

internal fun rewindCoverElevation(
    distanceFromCenter: Float,
    reduceMotion: Boolean,
): Dp {
    val distance = if (reduceMotion) 0f else abs(distanceFromCenter).coerceIn(0f, 1f)
    return (2f - distance).dp
}
