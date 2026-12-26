package app.logdate.feature.journals.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.AspectRatios
import app.logdate.ui.theme.Spacing

/** The narrowest a cover may be in a panel [panelWidth] wide. */
internal fun journalGridMinimumCoverWidth(panelWidth: Dp): Dp = (panelWidth * .23f).coerceIn(132.dp, 260.dp)

/**
 * The width of a cover that shows whole in [visibleHeight], or null where a full-size cover already does. A phone held
 * sideways is too short for one, so its covers get smaller in the same shape. Larger text keeps them wider.
 */
internal fun journalGridCompactCoverWidth(
    panelWidth: Dp,
    visibleHeight: Dp,
    fontScale: Float,
): Dp? {
    val narrowest = journalGridMinimumCoverWidth(panelWidth)
    val columns = ((panelWidth - Spacing.lg) / (narrowest + Spacing.lg)).toInt().coerceAtLeast(1)
    val fullWidth = ((panelWidth - Spacing.lg) / columns - Spacing.lg).coerceIn(narrowest, maxOf(narrowest, JournalCoverMaxWidth))
    if (fullWidth / AspectRatios.JOURNAL_COVER <= visibleHeight) return null
    val readable = NARROWEST_COVER_WIDTH * fontScale.coerceAtLeast(1f)
    return (visibleHeight * AspectRatios.JOURNAL_COVER).coerceAtLeast(readable).coerceAtMost(fullWidth)
}

/** A long word in a title still fits on one line at this width. */
internal val NARROWEST_COVER_WIDTH = 96.dp
