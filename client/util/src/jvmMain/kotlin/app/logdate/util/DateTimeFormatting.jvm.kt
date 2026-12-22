package app.logdate.util

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.number
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private fun LocalDate.toJavaLocalDate(): java.time.LocalDate = java.time.LocalDate.of(year, month.number, day)

/**
 * JVM implementation of localized date formatting.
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
    val javaDayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    return DayOfWeek.valueOf(javaDayOfWeek.name)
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

internal actual fun platformFormatMonthYear(date: LocalDate): String {
    val locale = Locale.getDefault()
    val formatter =
        monthYearFormatters.getOrPut(locale) {
            DateTimeFormatter.ofPattern(DatePatterns.monthAndYear(localizedPattern(FormatStyle.LONG, null, locale)), locale)
        }
    return date.toJavaLocalDate().format(formatter)
}

/** Desktop has no 24-hour setting LogDate can read, so it follows the default locale. */
internal actual fun platformHourCycle(): HourCycle =
    if (DatePatterns.usesTwentyFourHour(localizedPattern(null, FormatStyle.SHORT, Locale.getDefault()))) {
        HourCycle.TwentyFourHour
    } else {
        HourCycle.TwelveHour
    }

internal actual fun platformFormatClockTime(
    time: LocalTime,
    hourCycle: HourCycle,
): String {
    val locale = Locale.getDefault()
    val formatter =
        clockFormatters.getOrPut(locale to hourCycle) {
            val pattern = DatePatterns.withHourCycle(localizedPattern(null, FormatStyle.SHORT, locale), hourCycle, locale.language)
            DateTimeFormatter.ofPattern(pattern, locale)
        }
    return java.time.LocalTime
        .of(time.hour, time.minute)
        .format(formatter)
}

// DateTimeFormatter is immutable and thread-safe, so one per locale and style serves every caller.
private val clockFormatters = ConcurrentHashMap<Pair<Locale, HourCycle>, DateTimeFormatter>()
private val monthDayFormatters = ConcurrentHashMap<Pair<Locale, Boolean>, DateTimeFormatter>()
private val monthYearFormatters = ConcurrentHashMap<Locale, DateTimeFormatter>()

private fun localizedPattern(
    dateStyle: FormatStyle?,
    timeStyle: FormatStyle?,
    locale: Locale,
): String = DateTimeFormatterBuilder.getLocalizedDateTimePattern(dateStyle, timeStyle, IsoChronology.INSTANCE, locale)
