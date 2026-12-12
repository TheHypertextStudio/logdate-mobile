package app.logdate.client.location.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class BoundedReceiverWorkTest {
    private val scheduler = TestCoroutineScheduler()
    private val scope = CoroutineScope(StandardTestDispatcher(scheduler))
    private val pending = mockk<BroadcastReceiver.PendingResult>(relaxed = true)
    private val deadlines = mutableListOf<Pair<Duration, () -> Unit>>()

    private fun receiver(
        on: CoroutineScope = scope,
        block: suspend () -> Unit,
    ) = object : BroadcastReceiver() {
        override fun onReceive(
            context: Context,
            intent: Intent,
        ) = launchBoundedWork(
            on,
            "test work",
            scheduleDeadline = { delay, action -> deadlines += delay to action },
            block = block,
        )
    }.let { spyk(it) }
        .also { every { it.goAsync() } returns pending }

    @Test
    fun `work that never returns still finishes the broadcast before its deadline`() {
        receiver { awaitCancellation() }.onReceive(mockk(), mockk())

        scheduler.advanceTimeBy(RECEIVER_WORK_TIMEOUT.inWholeMilliseconds - 1)
        verify(exactly = 0) { pending.finish() }
        scheduler.advanceTimeBy(2)
        scheduler.runCurrent()
        verify(exactly = 1) { pending.finish() }
    }

    @Test
    fun `failing work finishes the broadcast at once`() {
        receiver { error("storage unavailable") }.onReceive(mockk(), mockk())

        scheduler.runCurrent()
        verify(exactly = 1) { pending.finish() }
    }

    @Test
    fun `a cancelled scope still finishes the broadcast`() {
        scope.cancel()
        receiver { awaitCancellation() }.onReceive(mockk(), mockk())

        scheduler.advanceTimeBy(1.seconds.inWholeMilliseconds)
        verify(exactly = 1) { pending.finish() }
    }

    @Test
    fun `work that never gets a thread still finishes the broadcast at the deadline`() {
        val busy = CoroutineScope(Executor { /* every worker is busy, so nothing ever runs */ }.asCoroutineDispatcher())
        receiver(on = busy) { }.onReceive(mockk(), mockk())

        verify(exactly = 0) { pending.finish() }
        assertEquals(listOf(RECEIVER_WORK_TIMEOUT), deadlines.map { it.first })
        deadlines.single().second()
        verify(exactly = 1) { pending.finish() }
    }

    @Test
    fun `the broadcast finishes once when the work ends before the deadline fires`() {
        receiver { }.onReceive(mockk(), mockk())
        scheduler.runCurrent()

        deadlines.single().second()
        verify(exactly = 1) { pending.finish() }
    }
}
