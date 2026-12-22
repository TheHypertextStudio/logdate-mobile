package app.logdate.util

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.YearMonth
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Checks exact clock and date text in pinned locales, so a change to the pattern editing shows up
 * as a wrong string rather than a vague containment failure.
 */
class LocaleClockFormattingTest {
    private lateinit var originalLocale: Locale

    @BeforeTest
    fun rememberLocale() {
        originalLocale = Locale.getDefault()
    }

    @AfterTest
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun `us english shows both clocks`() {
        Locale.setDefault(Locale.US)

        assertEquals("3:30 PM", LocalTime(15, 30).formatClockTime(HourCycle.TwelveHour).withPlainSpaces())
        assertEquals("15:30", LocalTime(15, 30).formatClockTime(HourCycle.TwentyFourHour))
        assertEquals("09:05", LocalTime(9, 5).formatClockTime(HourCycle.TwentyFourHour))
        assertEquals("12:00 AM", LocalTime(0, 0).formatClockTime(HourCycle.TwelveHour).withPlainSpaces())
        assertEquals(HourCycle.TwelveHour, platformHourCycle())
    }

    @Test
    fun `german defaults to a twenty four hour clock and can show twelve hours`() {
        Locale.setDefault(Locale.GERMANY)

        assertEquals(HourCycle.TwentyFourHour, platformHourCycle())
        assertEquals("15:30", LocalTime(15, 30).formatClockTime(HourCycle.TwentyFourHour))
        assertEquals("3:30 PM", LocalTime(15, 30).formatClockTime(HourCycle.TwelveHour).withPlainSpaces())
    }

    @Test
    fun `month and day follow the locale`() {
        val date = LocalDate(2025, 3, 5)

        Locale.setDefault(Locale.US)
        assertEquals("March 5", platformFormatMonthDay(date, includeYear = false))
        assertEquals("March 5, 2025", platformFormatMonthDay(date, includeYear = true))

        Locale.setDefault(Locale.FRANCE)
        assertEquals("5 mars", platformFormatMonthDay(date, includeYear = false))

        Locale.setDefault(Locale.GERMANY)
        assertEquals("5. März", platformFormatMonthDay(date, includeYear = false))

        Locale.setDefault(Locale.JAPAN)
        assertEquals("3月5日", platformFormatMonthDay(date, includeYear = false))
    }

    @Test
    fun `month and year follow the locale`() {
        val month = YearMonth(2026, 12)

        Locale.setDefault(Locale.US)
        assertEquals("December 2026", formatMonthYearLocalized(month))

        Locale.setDefault(Locale.FRANCE)
        assertEquals("décembre 2026", formatMonthYearLocalized(month))

        Locale.setDefault(Locale.JAPAN)
        assertEquals("2026年12月", formatMonthYearLocalized(month))

        // Russian names a month differently on its own than beside a day.
        Locale.setDefault(Locale.forLanguageTag("ru-RU"))
        assertEquals("декабрь 2026 г.", formatMonthYearLocalized(month).withPlainSpaces())
    }

    private fun String.withPlainSpaces(): String = replace('\u202F', ' ').replace('\u00A0', ' ')
}
