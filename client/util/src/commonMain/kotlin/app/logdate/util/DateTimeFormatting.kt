package app.logdate.util

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Returns the current date in the system's default time zone.
 *
 * @param timeZone The time zone to use for the current date. Defaults to the system's default time zone.
 */
fun LocalDate.Companion.now(timeZone: TimeZone = TimeZone.currentSystemDefault()): LocalDate =
    Clock.System
        .now()
        .toLocalDateTime(timeZone)
        .date

/**
 * Formats this date's month and day in the default locale, adding the year when it is not the
 * current year. For example, "March 13", "13 mars", or "March 13, 2024".
 */
fun LocalDateTime.toReadableDateShort(): String = date.toReadableDateShort()

/**
 * Formats this date's month and day in the default locale, adding the year when it is not the
 * current year. For example, "March 13", "13 mars", or "March 13, 2024".
 */
fun LocalDate.toReadableDateShort(today: LocalDate = LocalDate.now()): String =
    platformFormatMonthDay(this, includeYear = year != today.year)

/**
 * Converts an [Instant] into a short readable form
 *
 * For example, "March 13".
 */
fun Instant.toReadableDateShort(): String {
    val localDatetime = toLocalDateTime(TimeZone.currentSystemDefault())
    return localDatetime.toReadableDateShort()
}

/**
 * Converts an [Instant] into a short readable form with time, on the given [hourCycle].
 *
 * For example, "March 13, 3:30 PM" or "March 13, 15:30".
 */
fun Instant.toReadableDateTimeShort(hourCycle: HourCycle = systemHourCycle()): String {
    val localDatetime = toLocalDateTime(TimeZone.currentSystemDefault())
    return "${localDatetime.toReadableDateShort()}, ${localDatetime.time.formatClockTime(hourCycle)}"
}

/**
 * Converts an all-day [Instant] into a short readable **date** with no time of day.
 *
 * All-day events are anchored to UTC midnight of their date (see `Event.isAllDay`), so the date
 * is read back in [TimeZone.UTC]. Reading it in the local zone would shift the date in any
 * behind-UTC zone — the "5 p.m. the previous day" bug — and add a meaningless clock time.
 *
 * For example, "March 13".
 */
fun Instant.toReadableDateAllDay(): String = toLocalDateTime(TimeZone.UTC).date.toReadableDateShort()

/**
 * Formats a time range as a single short string. Returns the start timestamp alone when
 * the range collapses to a single moment (no end, or end equal to start). Otherwise returns
 * `"start – end"` separated by an en-dash.
 *
 * Both bounds are converted to the device's local time zone via [toReadableDateTimeShort], on
 * [hourCycle].
 *
 * When [isAllDay] is true the event has no time of day: the result is the start date alone via
 * [toReadableDateAllDay]. The end is intentionally dropped — calendar sources disagree on whether
 * an all-day end instant is inclusive or exclusive, so showing the start date keeps the output
 * unambiguous and stable across time zones.
 */
fun Instant.toReadableDateTimeRangeShort(
    end: Instant?,
    isAllDay: Boolean = false,
    hourCycle: HourCycle = systemHourCycle(),
): String {
    if (isAllDay) {
        return toReadableDateAllDay()
    }
    val startText = toReadableDateTimeShort(hourCycle)
    return if (end == null || end == this) {
        startText
    } else {
        "$startText – ${end.toReadableDateTimeShort(hourCycle)}"
    }
}

/**
 * Formats a LocalDate according to the current locale's full date format.
 * For example: "June 23, 2025" in US locale or "23 juin 2025" in French locale.
 *
 * @param date The date to format
 * @return A localized date string in long format
 */
expect fun formatDateLocalized(date: LocalDate): String

/** Formats [month] and its year in the current locale: "December 2026", "2026年12月". */
fun formatMonthYearLocalized(month: YearMonth): String = platformFormatMonthYear(month.firstDay)

/**
 * Returns the first day of the week according to the device's current locale.
 *
 * For example, Sunday in the US, Monday in most of Europe.
 */
expect fun getLocaleFirstDayOfWeek(): DayOfWeek

/** Formats [date]'s month and day, and its year when [includeYear], in the default locale. */
internal expect fun platformFormatMonthDay(
    date: LocalDate,
    includeYear: Boolean,
): String

/** Formats [date]'s month, named as it stands alone, and its year in the default locale. */
internal expect fun platformFormatMonthYear(date: LocalDate): String
