package app.logdate.client.location.tracking

import android.content.BroadcastReceiver
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Below the shortest broadcast deadline (10 s for a foreground broadcast), so a slow read never becomes an ANR. */
val RECEIVER_WORK_TIMEOUT: Duration = 8.seconds

/**
 * Runs [block] after [BroadcastReceiver.goAsync] and always finishes the broadcast within
 * [timeout]. Android reports an ANR when a pending broadcast outlives its deadline, even while the
 * main thread is idle, so work that can wait on storage or the network must be bounded here.
 */
fun BroadcastReceiver.launchBoundedWork(
    scope: CoroutineScope,
    description: String,
    timeout: Duration = RECEIVER_WORK_TIMEOUT,
    block: suspend () -> Unit,
) {
    val pending = goAsync()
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
            pending.finish()
        }
}
