package app.logdate.ui.common.formatting

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import app.logdate.util.HourCycle
import app.logdate.util.SystemClockFormat
import app.logdate.util.formatClockTime
import app.logdate.util.toReadableDateTimeRangeShort
import app.logdate.util.toReadableDateTimeShort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
fun currentHourCycle(): HourCycle = LocalHourCycle.current ?: SystemHourCycle.state.value

/**
 * This instant's time of day on the person's clock, for example "3:30 PM" or "15:30".
 */
@Composable
fun Instant.clockTime(timeZone: TimeZone = TimeZone.currentSystemDefault()): String = formatClockTime(currentHourCycle(), timeZone)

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

/**
 * One snapshot state for the whole process, so every time on screen recomposes together when the
 * clock setting changes, without each label running its own collector.
 */
private object SystemHourCycle {
    // First use is usually inside a composition's snapshot. Creating the state in the global
    // snapshot keeps it readable from every other snapshot, including ones taken earlier.
    private val mutableState = Snapshot.global { mutableStateOf(SystemClockFormat.hourCycle.value) }
    val state: State<HourCycle> = mutableState

    init {
        // The flow only changes from platform callbacks, never from composition, so writing the
        // snapshot state straight from the collector cannot happen mid-composition.
        CoroutineScope(Dispatchers.Unconfined).launch {
            SystemClockFormat.hourCycle.collect { mutableState.value = it }
        }
    }
}
