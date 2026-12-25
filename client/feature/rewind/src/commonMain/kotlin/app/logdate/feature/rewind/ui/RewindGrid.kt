@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.logdate.feature.rewind.ui.components.RewindSmallCover
import app.logdate.feature.rewind.ui.components.keepDatesWhole
import app.logdate.feature.rewind.ui.components.rewindDateLabel
import app.logdate.feature.rewind.ui.overview.RewindOverviewPeriod
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import app.logdate.ui.workspace.LocalWorkspaceBottomInset
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.rewind_create_selected_week
import logdate.client.feature.rewind.generated.resources.rewind_last_week
import logdate.client.feature.rewind.generated.resources.rewind_this_week_so_far
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

/**
 * One week in the grid. [period] is set for this week and last week, which can be opened before they have a story, so
 * [rewind] can be null for those two only.
 */
internal data class RewindGridWeek(
    val start: LocalDate,
    val period: RewindOverviewPeriod?,
    val rewind: RewindPreviewUiState?,
)

/**
 * Arranges [covers] for the grid by the day each week starts, newest first. [selected] is the cover of
 * [selectedPeriod]; the other recent week is found by its dates. A recent week without a saved story stands where its
 * dates put it, and is left out when the period can't be chosen.
 */
internal fun rewindGridWeeks(
    covers: List<RewindPreviewUiState>,
    selected: RewindPreviewUiState?,
    selectedPeriod: RewindOverviewPeriod,
    startOfThisWeek: LocalDate,
    canChoosePeriod: Boolean,
): List<RewindGridWeek> {
    val others = covers.filter { it.rewindId != selected?.rewindId }
    val recent =
        listOf(
            RewindOverviewPeriod.ThisWeek to startOfThisWeek,
            RewindOverviewPeriod.PreviousWeek to startOfThisWeek.minus(DAYS_IN_WEEK, DateTimeUnit.DAY),
        ).map { (period, start) ->
            val rewind = if (period == selectedPeriod) selected else others.firstOrNull { it.coversWeekFrom(start) }
            RewindGridWeek(start = rewind?.start ?: start, period = period, rewind = rewind)
        }.filter { it.rewind != null || canChoosePeriod }
    val recentIds = recent.mapNotNull { it.rewind?.rewindId }.toSet()
    val older =
        covers
            .filter { it.rewindId !in recentIds }
            .map { RewindGridWeek(start = it.start, period = null, rewind = it) }
    return (recent + older).sortedByDescending { it.start }
}

/**
 * Whether this is the story of the week starting on [start]. The day a week starts on can be changed after a story is
 * saved, so a week that is mostly the same one counts. A longer story, such as a year, never does.
 */
private fun RewindPreviewUiState.coversWeekFrom(start: LocalDate): Boolean =
    this.start.daysUntil(end) < DAYS_IN_WEEK && abs(start.daysUntil(this.start)) <= DAYS_IN_WEEK / 2

private const val DAYS_IN_WEEK = 7

/** Every Rewind as a small cover. Choosing one hands it back; the grid never starts playback. */
@Composable
internal fun RewindGrid(
    weeks: List<RewindGridWeek>,
    onChooseWeek: (RewindPreviewUiState) -> Unit,
    onChoosePeriod: (RewindOverviewPeriod) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val smallest = if (maxWidth >= 600.dp) 180.dp else 132.dp
        LazyVerticalGrid(
            columns = GridCells.Adaptive(smallest * fontScale.coerceAtMost(1.3f)),
            state = state,
            contentPadding =
                PaddingValues(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.sm,
                    bottom = Spacing.lg + LocalWorkspaceBottomInset.current,
                ),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize().testTag(REWIND_GRID_TAG),
        ) {
            items(weeks, key = { it.period?.name ?: it.rewind?.rewindId.toString() }) { (_, period, rewind) ->
                RewindSmallCover(
                    rewind = rewind,
                    label = gridLabel(period, rewind),
                    title = rewind?.takeIf { it.rewindAvailable }?.title,
                    emptyText = stringResource(Res.string.rewind_create_selected_week),
                    onClick = { if (rewind != null) onChooseWeek(rewind) else period?.let(onChoosePeriod) },
                    modifier = itemMotion().rewindBrowseBounds(rewindBrowseKey(rewind, period), rewind).gridCover(),
                )
            }
        }
    }
}

/** Names the two recent weeks, and gives the dates of every other. */
@Composable
private fun gridLabel(
    period: RewindOverviewPeriod?,
    rewind: RewindPreviewUiState?,
): String =
    when (period) {
        RewindOverviewPeriod.ThisWeek -> stringResource(Res.string.rewind_this_week_so_far)
        RewindOverviewPeriod.PreviousWeek -> stringResource(Res.string.rewind_last_week)
        null -> rewind?.let { rewindDateLabel(it).keepDatesWhole() }.orEmpty()
    }

/** Lets a tile glide to its new place when weeks arrive or the window changes size. */
@Composable
private fun LazyGridItemScope.itemMotion(): Modifier {
    val reduceMotion by rememberSystemReduceMotion()
    return if (reduceMotion) Modifier else Modifier.animateItem()
}

/** Fills the cell's width at the widest proportions a cover allows. */
private fun Modifier.gridCover(): Modifier = fillMaxWidth().aspectRatio(WIDEST_REWIND_COVER)

internal const val REWIND_GRID_TAG = "rewind_grid"
