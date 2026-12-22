package app.logdate.util

import android.icu.text.DateTimePatternGenerator
import android.icu.text.SimpleDateFormat
import android.icu.util.TimeZone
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
import java.util.Date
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
    if (AndroidClockSettings.context != null) {
        return formatWithSkeleton(if (includeYear) "yMMMMd" else "MMMMd", locale, date.toEpochDays() * MILLIS_PER_DAY)
    }
    val formatter =
        monthDayFormatters.getOrPut(locale to includeYear) {
            val longPattern = localizedPattern(FormatStyle.LONG, null, locale)
            DateTimeFormatter.ofPattern(if (includeYear) longPattern else DatePatterns.withoutYear(longPattern), locale)
        }
    return date.toJavaLocalDate().format(formatter)
}

internal actual fun platformFormatMonthYear(date: LocalDate): String {
    val locale = Locale.getDefault()
    if (AndroidClockSettings.context != null) return formatWithSkeleton("yMMMM", locale, date.toEpochDays() * MILLIS_PER_DAY)
    val formatter =
        monthYearFormatters.getOrPut(locale) {
            DateTimeFormatter.ofPattern(DatePatterns.monthAndYear(localizedPattern(FormatStyle.LONG, null, locale)), locale)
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
    if (AndroidClockSettings.context != null) {
        val skeleton = if (hourCycle == HourCycle.TwentyFourHour) "Hm" else "hm"
        return formatWithSkeleton(skeleton, locale, time.toMillisecondOfDay().toLong())
    }
    val formatter =
        clockFormatters.getOrPut(locale to hourCycle) {
            val pattern = DatePatterns.withHourCycle(localizedPattern(null, FormatStyle.SHORT, locale), hourCycle, locale.language)
            DateTimeFormatter.ofPattern(pattern, locale)
        }
    return java.time.LocalTime
        .of(time.hour, time.minute)
        .format(formatter)
}

/**
 * Formats [utcMillis], read in UTC, with the locale's own pattern for [skeleton]. This is how
 * Android writes dates and times itself, including where AM/PM goes ("午後3:30"). It needs the
 * framework, so it runs once the app has started; host tests and previews use the patterns below.
 */
private fun formatWithSkeleton(
    skeleton: String,
    locale: Locale,
    utcMillis: Long,
): String {
    val pattern =
        skeletonPatterns.getOrPut(skeleton to locale) {
            DateTimePatternGenerator.getInstance(locale).getBestPattern(skeleton)
        }
    // ICU's SimpleDateFormat understands every letter the pattern generator emits, such as the
    // day periods some Chinese locales use. It is not thread-safe, so each call gets its own.
    return SimpleDateFormat(pattern, locale)
        .apply { timeZone = UTC }
        .format(Date(utcMillis))
}

private const val MILLIS_PER_DAY = 86_400_000L
private val UTC: TimeZone by lazy { TimeZone.getTimeZone("UTC") }
private val skeletonPatterns = ConcurrentHashMap<Pair<String, Locale>, String>()

// DateTimeFormatter is immutable and thread-safe, so one per locale and style serves every caller.
private val clockFormatters = ConcurrentHashMap<Pair<Locale, HourCycle>, DateTimeFormatter>()
private val monthDayFormatters = ConcurrentHashMap<Pair<Locale, Boolean>, DateTimeFormatter>()
private val monthYearFormatters = ConcurrentHashMap<Locale, DateTimeFormatter>()

private fun localizedPattern(
    dateStyle: FormatStyle?,
    timeStyle: FormatStyle?,
    locale: Locale,
): String = DateTimeFormatterBuilder.getLocalizedDateTimePattern(dateStyle, timeStyle, IsoChronology.INSTANCE, locale)
