package app.logdate.wear.launch

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Where the watch app's startup is. There is no failed state: startup retries on its own until the
 * watch's storage opens, so the app never shows a screen it can't get past.
 */
internal sealed interface WearStartupState {
    data object Loading : WearStartupState

    data object Ready : WearStartupState
}

/**
 * Opens the watch's storage and finishes any interrupted removal before anything can read or record,
 * then recovers recordings and starts observers in the background.
 *
 * Each attempt has [attemptTimeout]. An attempt that fails or stalls (storage locked before the first
 * unlock, a slow disk on a cold boot, a removal still finishing) is retried after a backoff that
 * grows from [firstRetryDelay] to [maxRetryDelay]. [start] retries at once, so a foreground return or
 * unlock never waits out the backoff. Until an attempt succeeds the state stays [WearStartupState.Loading],
 * so captures and observers stay closed, the same as while the first attempt runs.
 */
internal class WearStartup(
    private val scope: CoroutineScope,
    private val openStorage: suspend () -> Unit,
    private val restoreRemoval: suspend () -> Unit,
    private val recoverRecording: suspend () -> Unit,
    private val startObservers: suspend () -> Unit,
    private val attemptTimeout: Duration = DEFAULT_ATTEMPT_TIMEOUT,
    private val firstRetryDelay: Duration = FIRST_RETRY_DELAY,
    private val maxRetryDelay: Duration = MAX_RETRY_DELAY,
) {
    private val mutableState = MutableStateFlow<WearStartupState>(WearStartupState.Loading)
    val state: StateFlow<WearStartupState> = mutableState.asStateFlow()
    private val retryNow = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    /** Starts startup, or, while it waits to retry, retries now. Does nothing once ready. */
    @Synchronized
    fun start() {
        if (state.value is WearStartupState.Ready) return
        if (job?.isActive == true) {
            retryNow.trySend(Unit)
            return
        }
        job = scope.launch { openUntilReady() }
    }

    private suspend fun openUntilReady() {
        var delay = firstRetryDelay
        var attempt = 1
        while (!attempt(attempt)) {
            withTimeoutOrNull(delay) { retryNow.receive() }
            delay = (delay * 2).coerceAtMost(maxRetryDelay)
            attempt++
        }
        mutableState.value = WearStartupState.Ready
        scope.launch {
            try {
                recoverRecording()
                startObservers()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Napier.e("Watch background startup failed; retained data remains available", error)
            }
        }
    }

    /** One attempt at opening storage and finishing a removal. True when both are done. */
    private suspend fun attempt(number: Int): Boolean {
        var stage = "opening-storage"
        return try {
            withTimeout(attemptTimeout) {
                openStorage()
                stage = "restoring-removal"
                restoreRemoval()
            }
            true
        } catch (timeout: TimeoutCancellationException) {
            Napier.e("Watch startup attempt $number timed out during $stage after $attemptTimeout; retrying", timeout)
            false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Napier.e("Watch startup attempt $number failed during $stage; retrying", error)
            false
        }
    }

    /** Waits until startup is ready. Callers that can't wait bound this with a timeout. */
    suspend fun awaitReady(): Boolean {
        state.first { it is WearStartupState.Ready }
        return true
    }

    companion object {
        val DEFAULT_ATTEMPT_TIMEOUT: Duration = 10.seconds
        val FIRST_RETRY_DELAY: Duration = 500.milliseconds
        val MAX_RETRY_DELAY: Duration = 30.seconds
    }
}
