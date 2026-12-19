package app.logdate.client.domain.rewind

import app.logdate.client.domain.fakes.resourceKeyText
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals

class GenerateRewindTitleUseCaseTest {
    private val zone = TimeZone.currentSystemDefault()
    private val generateTitle = GenerateRewindTitleUseCase(resolveText = resourceKeyText)

    @Test
    fun `a week ending at midnight is titled with its last day and not the next one`() =
        runTest {
            val start = LocalDate(2026, 12, 7).atStartOfDayIn(zone)
            val end = LocalDate(2026, 12, 14).atStartOfDayIn(zone)

            val title = generateTitle(start, end).title

            assertEquals(
                "rewind_title_week(" +
                    "rewind_title_date(rewind_title_month_december(), 7, 2026), " +
                    "rewind_title_date(rewind_title_month_december(), 13, 2026))",
                title,
            )
        }

    @Test
    fun `a period that ends at midnight after one day is titled as that day`() =
        runTest {
            val start = LocalDate(2025, 5, 4).atStartOfDayIn(zone)
            val end = LocalDate(2025, 5, 5).atStartOfDayIn(zone)

            assertEquals(
                "rewind_title_day(rewind_title_date(rewind_title_month_may(), 4, 2025))",
                generateTitle(start, end).title,
            )
        }
}
