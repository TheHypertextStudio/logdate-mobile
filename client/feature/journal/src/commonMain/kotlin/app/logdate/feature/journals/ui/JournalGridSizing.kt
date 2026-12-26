package app.logdate.feature.journals.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.AspectRatios

/** The narrowest a cover may be in a panel [panelWidth] wide. */
internal fun journalGridMinimumCoverWidth(panelWidth: Dp): Dp = (panelWidth * .23f).coerceIn(132.dp, 260.dp)

/**
 * The narrowest a cover may be when only [visibleHeight] is free for it. A panel too short for a full cover, as on a
 * phone held sideways, gets narrower covers so each one's name shows without scrolling. Larger text keeps them wider.
 */
internal fun journalGridMinimumCoverWidth(
    panelWidth: Dp,
    visibleHeight: Dp,
    fontScale: Float,
): Dp {
    val byWidth = journalGridMinimumCoverWidth(panelWidth)
    val fullCoverHeight = byWidth / AspectRatios.JOURNAL_COVER
    return if (fullCoverHeight <= visibleHeight) byWidth else minOf(byWidth, SHORT_PANEL_COVER_WIDTH * fontScale.coerceAtLeast(1f))
}

/** How tall a cover [coverWidth] wide is with [visibleHeight] free for it. It is never wider than it is tall. */
internal fun journalCoverHeight(
    coverWidth: Dp,
    visibleHeight: Dp,
): Dp = minOf(coverWidth / AspectRatios.JOURNAL_COVER, maxOf(visibleHeight, coverWidth * SHORTEST_COVER_RATIO))

private val SHORT_PANEL_COVER_WIDTH = 132.dp

/** The least height of a cover against its width, so it still reads as a book. */
private const val SHORTEST_COVER_RATIO = 1.15f
