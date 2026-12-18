package app.logdate.client.domain.rewind

import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant

/**
 * The last instant a Rewind period covers.
 *
 * A Rewind period ends at the first instant after it, such as midnight after the week's last day,
 * so dates shown for the period's end come from the instant just before [end]. A period whose end
 * does not come after its [start] covers only that instant.
 */
fun rewindPeriodLastInstant(
    start: Instant,
    end: Instant,
): Instant = if (end > start) end - 1.nanoseconds else end
