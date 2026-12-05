package app.logdate.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * How a clock time reads: "3:30 PM" or "15:30".
 */
enum class HourCycle {
    TwelveHour,
    TwentyFourHour,
}

/**
 * The person's clock preference as the platform reports it.
 *
 * - Android: the "Use 24-hour format" system setting, which follows the locale until the person
 *   changes it. Before the app has started, it falls back to the locale's convention.
 * - iOS: the 24-Hour Time setting, through the current locale.
 * - Desktop and web: the default locale's convention.
 *
 * [hourCycle] lets UI follow a change while it is on screen. Android refreshes it when the system
 * time settings change.
 */
object SystemClockFormat {
    private val current = MutableStateFlow(platformHourCycle())

    /** The current hour cycle. Updates when the platform setting changes. */
    val hourCycle: StateFlow<HourCycle> = current.asStateFlow()

    /** Reads the platform setting again and publishes it to [hourCycle]. */
    fun refresh(): HourCycle = platformHourCycle().also { current.value = it }
}

/**
 * Returns the person's current clock preference, read from the platform now. See [SystemClockFormat].
 */
fun systemHourCycle(): HourCycle = platformHourCycle()

/**
 * Formats this time of day in the default locale and [hourCycle], for example "3:30 PM" or "15:30".
 *
 * Newer locale data separates the time from AM/PM with a narrow no-break space, which some fonts
 * lack and older platforms don't emit. A plain no-break space reads the same everywhere and still
 * keeps "PM" on the same line as the time.
 */
fun LocalTime.formatClockTime(hourCycle: HourCycle = systemHourCycle()): String =
    platformFormatClockTime(this, hourCycle).replace(NARROW_NO_BREAK_SPACE, NO_BREAK_SPACE)

/**
 * Formats this instant's time of day in [timeZone], the default locale, and [hourCycle], for example
 * "3:30 PM" or "15:30".
 */
fun Instant.formatClockTime(
    hourCycle: HourCycle = systemHourCycle(),
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String = toLocalDateTime(timeZone).time.formatClockTime(hourCycle)

private const val NARROW_NO_BREAK_SPACE = '\u202F'
private const val NO_BREAK_SPACE = '\u00A0'

internal expect fun platformHourCycle(): HourCycle

internal expect fun platformFormatClockTime(
    time: LocalTime,
    hourCycle: HourCycle,
): String
