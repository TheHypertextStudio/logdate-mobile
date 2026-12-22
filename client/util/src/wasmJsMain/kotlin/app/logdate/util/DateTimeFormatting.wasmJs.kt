@file:OptIn(ExperimentalWasmJsInterop::class)

package app.logdate.util

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.number
import kotlin.js.ExperimentalWasmJsInterop

actual fun formatDateLocalized(date: LocalDate): String = intlMonthDay(date.year, date.month.number - 1, date.day, includeYear = true)

actual fun getLocaleFirstDayOfWeek(): DayOfWeek {
    // Default to Monday for web — no reliable browser API for locale first day of week
    return DayOfWeek.MONDAY
}

internal actual fun platformHourCycle(): HourCycle = if (intlUsesTwelveHour()) HourCycle.TwelveHour else HourCycle.TwentyFourHour

internal actual fun platformFormatClockTime(
    time: LocalTime,
    hourCycle: HourCycle,
): String = intlClockTime(time.hour, time.minute, hourCycle == HourCycle.TwelveHour)

internal actual fun platformFormatMonthDay(
    date: LocalDate,
    includeYear: Boolean,
): String = intlMonthDay(date.year, date.month.number - 1, date.day, includeYear)

internal actual fun platformFormatMonthYear(date: LocalDate): String = intlMonthYear(date.year, date.month.number - 1)

private fun intlUsesTwelveHour(): Boolean = js("new Intl.DateTimeFormat(undefined, { hour: 'numeric' }).resolvedOptions().hour12 === true")

// The parameters are read by name inside the JavaScript, which detekt cannot see.
@Suppress("UnusedParameter")
private fun intlClockTime(
    hour: Int,
    minute: Int,
    twelveHour: Boolean,
): String =
    js(
        "new Intl.DateTimeFormat(undefined, " +
            "{ hour: 'numeric', minute: '2-digit', hourCycle: twelveHour ? 'h12' : 'h23', timeZone: 'UTC' })" +
            ".format(new Date(Date.UTC(2000, 0, 1, hour, minute)))",
    )

// The parameters are read by name inside the JavaScript, which detekt cannot see.
@Suppress("UnusedParameter")
private fun intlMonthDay(
    year: Int,
    monthIndex: Int,
    day: Int,
    includeYear: Boolean,
): String =
    js(
        "new Intl.DateTimeFormat(undefined, " +
            "{ year: includeYear ? 'numeric' : undefined, month: 'long', day: 'numeric', timeZone: 'UTC' })" +
            ".format(new Date(Date.UTC(year, monthIndex, day)))",
    )

// The parameters are read by name inside the JavaScript, which detekt cannot see.
@Suppress("UnusedParameter")
private fun intlMonthYear(
    year: Int,
    monthIndex: Int,
): String =
    js(
        "new Intl.DateTimeFormat(undefined, { year: 'numeric', month: 'long', timeZone: 'UTC' })" +
            ".format(new Date(Date.UTC(year, monthIndex, 1)))",
    )
