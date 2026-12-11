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
 * Where the watch app's startup is. There is no failed state. Startup either opens the journal or
 * stops on one of two states the person can end: [StorageFull] (free space) and [NeedsUpdate]
 * (update the app). Every other cause is handled without them; see [JournalFault].
 */
internal sealed interface WearStartupState {
    data object Loading : WearStartupState

    data object Ready : WearStartupState

    /** The watch has no room to open the journal, even after its reserve was released. Startup checks again when the person comes back. */
    data object StorageFull : WearStartupState

    /** A newer version of the app wrote the journal. Startup checks again when the person comes back. */
    data object NeedsUpdate : WearStartupState
}

/**
 * Opens the watch's journal and finishes any interrupted removal before anything can read or record,
 * then recovers recordings and starts observers in the background.
 *
 * A failed open is sorted by [faultOf], and each [JournalFault] has one way out:
 * - [JournalFault.STORAGE_FULL] first runs [freeSpace], which releases the space the app holds back
 *   for this ([StorageReserve]), and tries again at once. Each call that returns true freed space
 *   that nothing puts back before startup is ready, so this ends. Only when nothing was left to free
 *   does it show [WearStartupState.StorageFull].
 * - [JournalFault.STORAGE_FULL] with nothing to free and [JournalFault.NEEDS_UPDATE] show a state with
 *   the fix, and [start] (the person coming back) checks again.
 * - [JournalFault.BUSY] is tried [BUSY_ATTEMPTS] times, then treated as unreadable.
 * - [JournalFault.UNREADABLE] sets the file aside with [setAsideJournal] (nothing is deleted) and
 *   opens a new journal at once.
 *
 * An attempt that passes [attemptTimeout] is the disk still working, not a failure: it waits and
 * checks again, and never counts toward setting the journal aside. What is left after a journal was
 * set aside, a new empty file that still fails, means the watch's storage itself is failing; startup
 * keeps checking with a growing wait, since nothing on the watch can fix that.
 */
internal class WearStartup(
    private val scope: CoroutineScope,
    private val openStorage: suspend () -> Unit,
    private val restoreRemoval: suspend () -> Unit,
    private val recoverRecording: suspend () -> Unit,
    private val startObservers: suspend () -> Unit,
    private val setAsideJournal: suspend () -> Boolean = { false },
    private val freeSpace: suspend () -> Boolean = { false },
    private val faultOf: (Throwable) -> JournalFault = ::journalFaultOf,
    private val attemptTimeout: Duration = DEFAULT_ATTEMPT_TIMEOUT,
    private val firstRetryDelay: Duration = FIRST_RETRY_DELAY,
    private val maxRetryDelay: Duration = MAX_RETRY_DELAY,
) {
    private val mutableState = MutableStateFlow<WearStartupState>(WearStartupState.Loading)
    val state: StateFlow<WearStartupState> = mutableState.asStateFlow()
    private val retryNow = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    /** Starts startup, or, while it waits, checks again now. Does nothing once ready. */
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
        var wait = firstRetryDelay
        var busy = 0
        var setAside = false
        var attempt = 1
        while (true) {
            val outcome = attempt(attempt++)
            val next: Next =
                when (outcome) {
                    Outcome.Opened -> {
                        break
                    }

                    Outcome.Stalled, Outcome.RemovalUnfinished -> {
                        Next.Wait
                    }

                    is Outcome.OpenFailed -> {
                        if (outcome.fault == JournalFault.BUSY) busy++
                        nextAfter(outcome.fault, busy)
                    }
                }
            when (next) {
                is Next.Ask -> {
                    mutableState.value = next.state
                    retryNow.receive()
                }

                Next.Retry -> {
                    mutableState.value = WearStartupState.Loading
                }

                Next.SetAside -> {
                    mutableState.value = WearStartupState.Loading
                    if (!setAside && setAsideJournal()) {
                        setAside = true
                        busy = 0
                        continue
                    }
                    Napier.e("The watch's storage failed again after its journal was set aside; checking again")
                    withTimeoutOrNull(wait) { retryNow.receive() }
                    wait = (wait * 2).coerceAtMost(maxRetryDelay)
                }

                Next.Wait -> {
                    mutableState.value = WearStartupState.Loading
                    withTimeoutOrNull(wait) { retryNow.receive() }
                    wait = (wait * 2).coerceAtMost(maxRetryDelay)
                }
            }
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

    /** The one way out of [fault]; [busy] counts the busy failures so far. */
    private suspend fun nextAfter(
        fault: JournalFault,
        busy: Int,
    ): Next =
        when (fault) {
            JournalFault.STORAGE_FULL -> if (freeSpace()) Next.Retry else Next.Ask(WearStartupState.StorageFull)
            JournalFault.NEEDS_UPDATE -> Next.Ask(WearStartupState.NeedsUpdate)
            JournalFault.BUSY -> if (busy < BUSY_ATTEMPTS) Next.Wait else Next.SetAside
            JournalFault.UNREADABLE -> Next.SetAside
        }

    /** One attempt at opening the journal and finishing a removal. */
    private suspend fun attempt(number: Int): Outcome {
        var opened = false
        return try {
            withTimeout(attemptTimeout) {
                openStorage()
                opened = true
                restoreRemoval()
            }
            Outcome.Opened
        } catch (timeout: TimeoutCancellationException) {
            Napier.w(
                "Watch startup attempt $number is still ${if (opened) "finishing a removal" else "opening the journal"} after $attemptTimeout",
            )
            Outcome.Stalled
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (opened) {
                Napier.e("Watch startup attempt $number couldn't finish this watch's removal yet", error)
                Outcome.RemovalUnfinished
            } else {
                val fault = faultOf(error)
                Napier.e("Watch startup attempt $number couldn't open the journal ($fault)", error)
                Outcome.OpenFailed(fault)
            }
        }
    }

    private sealed interface Outcome {
        data object Opened : Outcome

        data object Stalled : Outcome

        data object RemovalUnfinished : Outcome

        data class OpenFailed(
            val fault: JournalFault,
        ) : Outcome
    }

    private sealed interface Next {
        data object Wait : Next

        data object Retry : Next

        data object SetAside : Next

        data class Ask(
            val state: WearStartupState,
        ) : Next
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

        /** Tries of a locked or briefly failing file before it is treated as unreadable. */
        const val BUSY_ATTEMPTS = 3
    }
}
