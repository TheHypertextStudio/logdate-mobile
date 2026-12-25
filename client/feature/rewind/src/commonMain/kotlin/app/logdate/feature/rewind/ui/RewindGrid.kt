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
import androidx.compose.runtime.remember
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
import kotlinx.datetime.minus
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.rewind_create_selected_week
import logdate.client.feature.rewind.generated.resources.rewind_last_week
import logdate.client.feature.rewind.generated.resources.rewind_this_week_so_far
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

/** Every week the grid shows: the two newest, which can be opened before they have a story, then the rest. */
internal data class RewindGridWeeks(
    val thisWeek: RewindPreviewUiState?,
    val lastWeek: RewindPreviewUiState?,
    val older: List<RewindPreviewUiState>,
) {
    /** The two newest weeks. One without a story is left out when the period can't be chosen. */
    fun recent(canChoosePeriod: Boolean): List<Pair<RewindOverviewPeriod, RewindPreviewUiState?>> =
        listOf(RewindOverviewPeriod.ThisWeek to thisWeek, RewindOverviewPeriod.PreviousWeek to lastWeek)
            .filter { (_, week) -> week != null || canChoosePeriod }

    /** Where a week stands in the grid, or null when the grid doesn't show it. */
    fun indexOf(
        rewindId: Uuid,
        canChoosePeriod: Boolean,
    ): Int? =
        (recent(canChoosePeriod).map { (_, week) -> week } + older)
            .indexOfFirst { it?.rewindId == rewindId }
            .takeIf { it >= 0 }
}

/**
 * Arranges [covers], newest first, for the grid. [selected] is the cover of [selectedPeriod]; the other recent week
 * is found by its start date, and is null when it has no saved story.
 */
internal fun rewindGridWeeks(
    covers: List<RewindPreviewUiState>,
    selected: RewindPreviewUiState?,
    selectedPeriod: RewindOverviewPeriod,
    startOfThisWeek: LocalDate,
): RewindGridWeeks {
    val startOfLastWeek = startOfThisWeek.minus(7, DateTimeUnit.DAY)
    val others = covers.filter { it.rewindId != selected?.rewindId }

    fun weekFrom(start: LocalDate) = others.firstOrNull { it.start == start && it.end < start.plusWeek() }
    val thisWeek = if (selectedPeriod == RewindOverviewPeriod.ThisWeek) selected else weekFrom(startOfThisWeek)
    val lastWeek = if (selectedPeriod == RewindOverviewPeriod.PreviousWeek) selected else weekFrom(startOfLastWeek)
    val recent = setOfNotNull(thisWeek?.rewindId, lastWeek?.rewindId)
    return RewindGridWeeks(
        thisWeek = thisWeek,
        lastWeek = lastWeek,
        older = covers.filter { it.rewindId !in recent },
    )
}

private fun LocalDate.plusWeek(): LocalDate = LocalDate.fromEpochDays(toEpochDays() + 7)

/** Every Rewind as a small cover. Choosing one hands it back; the grid never starts playback. */
@Composable
internal fun RewindGrid(
    weeks: RewindGridWeeks,
    onChooseWeek: (RewindPreviewUiState) -> Unit,
    onChoosePeriod: (RewindOverviewPeriod) -> Unit,
    modifier: Modifier = Modifier,
    canChoosePeriod: Boolean = true,
    state: LazyGridState = rememberLazyGridState(),
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val recent = remember(weeks, canChoosePeriod) { weeks.recent(canChoosePeriod) }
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
            items(recent, key = { (period, _) -> period.name }) { (period, week) ->
                RewindSmallCover(
                    rewind = week,
                    label =
                        stringResource(
                            if (period ==
                                RewindOverviewPeriod.ThisWeek
                            ) {
                                Res.string.rewind_this_week_so_far
                            } else {
                                Res.string.rewind_last_week
                            },
                        ),
                    emptyText = stringResource(Res.string.rewind_create_selected_week),
                    onClick = { if (week != null) onChooseWeek(week) else onChoosePeriod(period) },
                    modifier = itemMotion().rewindBrowseBounds(rewindBrowseKey(week, period)).gridCover(),
                )
            }
            items(weeks.older, key = { it.rewindId.toString() }) { rewind ->
                RewindSmallCover(
                    rewind = rewind,
                    label = rewindDateLabel(rewind).keepDatesWhole(),
                    onClick = { onChooseWeek(rewind) },
                    modifier = itemMotion().rewindBrowseBounds(rewindBrowseKey(rewind, period = null)).gridCover(),
                )
            }
        }
    }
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
