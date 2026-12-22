package app.logdate.util

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.number
import platform.Foundation.NSCalendar
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterLongStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSTimeZone
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeZoneWithName

/**
 * iOS implementation of localized date formatting.
 * Uses the system locale and formatting settings.
 */
actual fun formatDateLocalized(date: LocalDate): String {
    // Create NSDate from LocalDate
    // Note: NSDate uses time interval since 1970-01-01 00:00:00 UTC
    // To create a correct NSDate from a LocalDate, we need to account for the date only
    // Create a timestamp for the start of the day (midnight)
    val startOfDay =
        kotlinx.datetime
            .LocalDate(
                date.year,
                date.month.number,
                date.day,
            ).atStartOfDayIn(kotlinx.datetime.TimeZone.currentSystemDefault())
    val timestamp = startOfDay.epochSeconds

    val nsDate = NSDate.dateWithTimeIntervalSince1970(timestamp.toDouble())

    val formatter =
        NSDateFormatter().apply {
            dateStyle = NSDateFormatterLongStyle
            timeStyle = NSDateFormatterNoStyle
            locale = NSLocale.currentLocale
        }

    return formatter.stringFromDate(nsDate)
}

actual fun getLocaleFirstDayOfWeek(): DayOfWeek {
    // NSCalendar firstWeekday: 1 = Sunday, 2 = Monday, ..., 7 = Saturday
    val firstWeekday = NSCalendar.currentCalendar().firstWeekday.toInt()
    return when (firstWeekday) {
        1 -> DayOfWeek.SUNDAY
        2 -> DayOfWeek.MONDAY
        3 -> DayOfWeek.TUESDAY
        4 -> DayOfWeek.WEDNESDAY
        5 -> DayOfWeek.THURSDAY
        6 -> DayOfWeek.FRIDAY
        7 -> DayOfWeek.SATURDAY
        else -> DayOfWeek.MONDAY
    }
}

/** Reads the 24-Hour Time setting, which iOS applies to the current locale's time format. */
internal actual fun platformHourCycle(): HourCycle {
    val pattern =
        NSDateFormatter()
            .apply {
                locale = NSLocale.currentLocale
                setLocalizedDateFormatFromTemplate("j")
            }.dateFormat
    return if (DatePatterns.usesTwentyFourHour(pattern)) HourCycle.TwentyFourHour else HourCycle.TwelveHour
}

internal actual fun platformFormatClockTime(
    time: LocalTime,
    hourCycle: HourCycle,
): String {
    val formatter =
        NSDateFormatter().apply {
            locale = NSLocale.currentLocale
            timeZone = utc()
            setLocalizedDateFormatFromTemplate(if (hourCycle == HourCycle.TwentyFourHour) "Hm" else "hm")
        }
    return formatter.stringFromDate(NSDate.dateWithTimeIntervalSince1970(time.toSecondOfDay().toDouble()))
}

internal actual fun platformFormatMonthDay(
    date: LocalDate,
    includeYear: Boolean,
): String = formatWithTemplate(if (includeYear) "yMMMMd" else "MMMMd", date)

internal actual fun platformFormatMonthYear(date: LocalDate): String = formatWithTemplate("yMMMM", date)

private fun formatWithTemplate(
    template: String,
    date: LocalDate,
): String {
    val formatter =
        NSDateFormatter().apply {
            locale = NSLocale.currentLocale
            timeZone = utc()
            setLocalizedDateFormatFromTemplate(template)
        }
    val secondsSinceEpoch = date.toEpochDays() * SECONDS_PER_DAY
    return formatter.stringFromDate(NSDate.dateWithTimeIntervalSince1970(secondsSinceEpoch.toDouble()))
}

private const val SECONDS_PER_DAY = 86_400L

private fun utc(): NSTimeZone = checkNotNull(NSTimeZone.timeZoneWithName("UTC")) { "UTC is always available" }
