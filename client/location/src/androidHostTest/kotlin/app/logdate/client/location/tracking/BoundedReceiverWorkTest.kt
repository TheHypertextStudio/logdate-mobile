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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class BoundedReceiverWorkTest {
    private val scheduler = TestCoroutineScheduler()
    private val scope = CoroutineScope(StandardTestDispatcher(scheduler))
    private val pending = mockk<BroadcastReceiver.PendingResult>(relaxed = true)

    private fun receiver(block: suspend () -> Unit) =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) = launchBoundedWork(scope, "test work", block = block)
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
}
