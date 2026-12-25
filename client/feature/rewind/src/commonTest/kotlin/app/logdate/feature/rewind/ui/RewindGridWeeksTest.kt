package app.logdate.feature.rewind.ui

import app.logdate.feature.rewind.ui.overview.RewindOverviewPeriod
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class RewindGridWeeksTest {
    private val thisWeek = week(LocalDate(2026, 10, 26))
    private val lastWeek = week(LocalDate(2026, 10, 19))
    private val october = week(LocalDate(2026, 10, 12))
    private val september = week(LocalDate(2026, 9, 28))

    @Test fun recentWeeksComeFirstAndTheRestAreGroupedByMonth() {
        val weeks = arrange(listOf(thisWeek, lastWeek, october, september), thisWeek, RewindOverviewPeriod.ThisWeek)
        assertEquals(thisWeek, weeks.thisWeek)
        assertEquals(lastWeek, weeks.lastWeek)
        assertEquals(listOf(YearMonth(2026, 10) to listOf(october), YearMonth(2026, 9) to listOf(september)), weeks.months)
    }

    @Test fun aRecentWeekWithoutASavedStoryIsStillOffered() {
        val weeks = arrange(listOf(lastWeek, october), lastWeek, RewindOverviewPeriod.PreviousWeek)
        assertNull(weeks.thisWeek)
        assertEquals(lastWeek, weeks.lastWeek)
        assertEquals(listOf(october), weeks.months.single().second)
    }

    @Test fun aYearStartingWithARecentWeekIsNotMistakenForThatWeek() {
        val year = lastWeek.copy(end = LocalDate(2027, 10, 18))
        val weeks = arrange(listOf(thisWeek, year), thisWeek, RewindOverviewPeriod.ThisWeek)
        assertNull(weeks.lastWeek)
        assertEquals(listOf(year), weeks.months.single().second)
    }

    private fun arrange(
        covers: List<RewindPreviewUiState>,
        selected: RewindPreviewUiState,
        period: RewindOverviewPeriod,
    ) = rewindGridWeeks(covers, selected, period, startOfThisWeek = LocalDate(2026, 10, 26))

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
