package app.logdate.ui.common.formatting

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.logdate.util.HourCycle
import app.logdate.util.SystemClockFormat
import app.logdate.util.formatClockTime
import app.logdate.util.toReadableDateTimeRangeShort
import app.logdate.util.toReadableDateTimeShort
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

/**
 * Pins the hour cycle for everything below it.
 *
 * The app leaves this unset, so times follow the person's clock setting. Screenshot scenes and
 * tests pin it, because a reference recorded on a 24-hour machine would otherwise fail on a
 * 12-hour one with no code having changed.
 */
val LocalHourCycle = staticCompositionLocalOf<HourCycle?> { null }

/**
 * The hour cycle for times in this composition: the pinned [LocalHourCycle], or the person's clock
 * setting. Reading it recomposes when that setting changes.
 */
@Composable
fun currentHourCycle(): HourCycle {
    val system by SystemClockFormat.hourCycle.collectAsState()
    return LocalHourCycle.current ?: system
}

/**
 * This instant's time of day on the person's clock, for example "3:30 PM" or "15:30".
 */
@Composable
fun Instant.clockTime(timeZone: TimeZone = TimeZone.currentSystemDefault()): String =
    formatClockTime(currentHourCycle(), timeZone)

/**
 * This time of day on the person's clock, for example "3:30 PM" or "15:30".
 */
@Composable
fun LocalTime.clockTime(): String = formatClockTime(currentHourCycle())

/**
 * This instant's date and time of day on the person's clock, for example "March 13, 3:30 PM".
 */
@Composable
fun Instant.dateAndClockTime(): String = toReadableDateTimeShort(currentHourCycle())

/**
 * A date and time range on the person's clock. See [toReadableDateTimeRangeShort].
 */
@Composable
fun Instant.dateAndClockTimeRange(
    end: Instant?,
    isAllDay: Boolean = false,
): String = toReadableDateTimeRangeShort(end, isAllDay, currentHourCycle())
