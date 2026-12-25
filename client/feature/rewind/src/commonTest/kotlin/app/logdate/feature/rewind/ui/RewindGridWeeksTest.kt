package app.logdate.feature.rewind.ui

import app.logdate.feature.rewind.ui.overview.RewindOverviewPeriod
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class RewindGridWeeksTest {
    private val thisWeek = week(LocalDate(2026, 10, 26))
    private val lastWeek = week(LocalDate(2026, 10, 19))
    private val october = week(LocalDate(2026, 10, 12))
    private val september = week(LocalDate(2026, 9, 28))

    @Test fun weeksRunFromNewestToOldest() {
        val weeks = arrange(listOf(october, thisWeek, september, lastWeek), thisWeek, RewindOverviewPeriod.ThisWeek)
        assertEquals(listOf(thisWeek, lastWeek, october, september), weeks.map { it.rewind })
        assertEquals(listOf(RewindOverviewPeriod.ThisWeek, RewindOverviewPeriod.PreviousWeek, null, null), weeks.map { it.period })
    }

    @Test fun aRecentWeekWithoutASavedStoryStandsWhereItsDatesPutIt() {
        val weeks = arrange(listOf(thisWeek, october), thisWeek, RewindOverviewPeriod.ThisWeek)
        assertEquals(listOf(thisWeek, null, october), weeks.map { it.rewind })
        assertEquals(LocalDate(2026, 10, 19), weeks[1].start)
    }

    @Test fun anOlderOpenWeekNeverStandsAheadOfANewerOne() {
        val weeks = arrange(listOf(october), october, RewindOverviewPeriod.ThisWeek)
        assertEquals(listOf(null, october), weeks.map { it.rewind })
    }

    @Test fun aRecentWeekIsLeftOutWhenItCannotBeChosen() {
        val weeks = arrange(listOf(thisWeek, october), thisWeek, RewindOverviewPeriod.ThisWeek, canChoosePeriod = false)
        assertEquals(listOf(thisWeek, october), weeks.map { it.rewind })
    }

    @Test fun aWeekSavedWithAnotherFirstDayIsNotOfferedAgain() {
        val sunday = week(LocalDate(2026, 10, 18))
        val weeks = arrange(listOf(thisWeek, sunday), thisWeek, RewindOverviewPeriod.ThisWeek)
        assertEquals(listOf(thisWeek, sunday), weeks.map { it.rewind })
    }

    @Test fun aYearStartingWithARecentWeekIsNotMistakenForThatWeek() {
        val year = lastWeek.copy(end = LocalDate(2027, 10, 18))
        val weeks = arrange(listOf(thisWeek, year), thisWeek, RewindOverviewPeriod.ThisWeek)
        assertEquals(listOf(thisWeek, null, year), weeks.map { it.rewind })
    }

    private fun arrange(
        covers: List<RewindPreviewUiState>,
        selected: RewindPreviewUiState,
        period: RewindOverviewPeriod,
        canChoosePeriod: Boolean = true,
    ) = rewindGridWeeks(covers, selected, period, startOfThisWeek = LocalDate(2026, 10, 26), canChoosePeriod = canChoosePeriod)

    private fun week(start: LocalDate) =
        RewindPreviewUiState(
            message = "",
            rewindId = Uuid.random(),
            label = "",
            title = "",
            start = start,
            end = LocalDate.fromEpochDays(start.toEpochDays() + 6),
            rewindAvailable = true,
        )
}
