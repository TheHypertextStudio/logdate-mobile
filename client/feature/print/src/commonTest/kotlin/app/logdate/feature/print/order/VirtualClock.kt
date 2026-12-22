package app.logdate.feature.print.order

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * Tells the time a test has skipped to, starting on a Friday afternoon.
 *
 * With the real clock, a printer that waits for an order's next change would wait forever, because skipping
 * ahead doesn't move that clock.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VirtualClock(
    private val scheduler: TestCoroutineScheduler,
) : Clock {
    override fun now(): Instant = Instant.parse("2026-12-18T14:00:00Z") + scheduler.currentTime.milliseconds
}
