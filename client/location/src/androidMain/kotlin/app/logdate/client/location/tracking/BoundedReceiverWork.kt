package app.logdate.client.location.tracking

import android.content.BroadcastReceiver
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Below the shortest broadcast deadline (10 s for a foreground broadcast), so a slow read never becomes an ANR. */
val RECEIVER_WORK_TIMEOUT: Duration = 8.seconds

/**
 * Runs [block] after [BroadcastReceiver.goAsync] and always finishes the broadcast within
 * [timeout]. Android reports an ANR when a pending broadcast outlives its deadline, even while the
 * main thread is idle, so work that can wait on storage or the network must be bounded here.
 *
 * The deadline starts now, on its own thread, rather than inside the coroutine: a coroutine that
 * waits for a free worker, or blocks in a call that ignores cancellation (a Koin lookup, file or
 * database I/O), would otherwise hold the broadcast open long after [timeout].
 */
fun BroadcastReceiver.launchBoundedWork(
    scope: CoroutineScope,
    description: String,
    timeout: Duration = RECEIVER_WORK_TIMEOUT,
    scheduleDeadline: (Duration, () -> Unit) -> Unit = ::scheduleOnDeadlineThread,
    block: suspend () -> Unit,
) {
    val pending = goAsync()
    val finished = AtomicBoolean(false)

    fun finishOnce(): Boolean = finished.compareAndSet(false, true).also { first -> if (first) pending.finish() }

    scheduleDeadline(timeout) {
        if (finishOnce()) Napier.w("Finished the broadcast to $description after $timeout; the work was still running")
    }
    scope
        .launch {
            try {
                withTimeout(timeout) { block() }
            } catch (timedOut: TimeoutCancellationException) {
                Napier.w("Stopped $description after $timeout so the broadcast finishes in time")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Napier.w("Failed to $description", error)
            }
        }.invokeOnCompletion {
            // Also runs when the scope was cancelled before the coroutine started.
            finishOnce()
        }
}

private val deadlineThread: ScheduledExecutorService by lazy {
    Executors.newSingleThreadScheduledExecutor { task -> Thread(task, "BroadcastDeadline").apply { isDaemon = true } }
}

private fun scheduleOnDeadlineThread(
    delay: Duration,
    action: () -> Unit,
) {
    deadlineThread.schedule(action, delay.inWholeMilliseconds, TimeUnit.MILLISECONDS)
}
