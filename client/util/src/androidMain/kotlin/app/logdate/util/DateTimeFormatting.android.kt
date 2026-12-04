package app.logdate.util

import android.text.format.DateFormat
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.number
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private fun LocalDate.toJavaLocalDate(): java.time.LocalDate = java.time.LocalDate.of(year, month.number, day)

/**
 * Android implementation of localized date formatting.
 * Uses the system locale and formatting settings.
 */
actual fun formatDateLocalized(date: LocalDate): String {
    val javaLocalDate = date.toJavaLocalDate()
    val formatter =
        DateTimeFormatter
            .ofLocalizedDate(FormatStyle.LONG)
            .withLocale(Locale.getDefault())
    return javaLocalDate.format(formatter)
}

actual fun getLocaleFirstDayOfWeek(): DayOfWeek {
    val calendarFirstDay = Calendar.getInstance(Locale.getDefault()).firstDayOfWeek
    return when (calendarFirstDay) {
        Calendar.MONDAY -> DayOfWeek.MONDAY
        Calendar.TUESDAY -> DayOfWeek.TUESDAY
        Calendar.WEDNESDAY -> DayOfWeek.WEDNESDAY
        Calendar.THURSDAY -> DayOfWeek.THURSDAY
        Calendar.FRIDAY -> DayOfWeek.FRIDAY
        Calendar.SATURDAY -> DayOfWeek.SATURDAY
        else -> DayOfWeek.SUNDAY
    }
}

internal actual fun platformFormatMonthDay(
    date: LocalDate,
    includeYear: Boolean,
): String {
    val locale = Locale.getDefault()
    val formatter =
        monthDayFormatters.getOrPut(locale to includeYear) {
            val longPattern = localizedPattern(FormatStyle.LONG, null, locale)
            DateTimeFormatter.ofPattern(if (includeYear) longPattern else DatePatterns.withoutYear(longPattern), locale)
        }
    return date.toJavaLocalDate().format(formatter)
}

/**
 * Reads the "Use 24-hour format" system setting once the app has started (see
 * [AndroidClockSettings]), and the locale's convention before that.
 */
internal actual fun platformHourCycle(): HourCycle {
    val uses24Hour =
        AndroidClockSettings.context?.let(DateFormat::is24HourFormat)
            ?: DatePatterns.usesTwentyFourHour(localizedPattern(null, FormatStyle.SHORT, Locale.getDefault()))
    return if (uses24Hour) HourCycle.TwentyFourHour else HourCycle.TwelveHour
}

internal actual fun platformFormatClockTime(
    time: LocalTime,
    hourCycle: HourCycle,
): String {
    val locale = Locale.getDefault()
    val formatter =
        clockFormatters.getOrPut(locale to hourCycle) {
            DateTimeFormatter.ofPattern(DatePatterns.withHourCycle(localizedPattern(null, FormatStyle.SHORT, locale), hourCycle), locale)
        }
    return java.time.LocalTime
        .of(time.hour, time.minute)
        .format(formatter)
}

// DateTimeFormatter is immutable and thread-safe, so one per locale and style serves every caller.
private val clockFormatters = ConcurrentHashMap<Pair<Locale, HourCycle>, DateTimeFormatter>()
private val monthDayFormatters = ConcurrentHashMap<Pair<Locale, Boolean>, DateTimeFormatter>()

private fun localizedPattern(
    dateStyle: FormatStyle?,
    timeStyle: FormatStyle?,
    locale: Locale,
): String = DateTimeFormatterBuilder.getLocalizedDateTimePattern(dateStyle, timeStyle, IsoChronology.INSTANCE, locale)
