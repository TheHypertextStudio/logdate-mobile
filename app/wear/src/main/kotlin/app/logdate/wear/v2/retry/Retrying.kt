package app.logdate.wear.v2.retry

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The wait before retry number [attempt] (from 0): 0.5 s, doubling up to [MAX_RETRY_DELAY]. */
internal fun retryDelay(attempt: Long): Duration {
    var wait = FIRST_RETRY_DELAY
    repeat(attempt.coerceAtMost(MAX_DOUBLINGS).toInt()) { wait *= 2 }
    return wait.coerceAtMost(MAX_RETRY_DELAY)
}

/**
 * A watch screen's journal read. The journal opened and passed its check before any screen could
 * show, so a failure here means the watch's storage failed underneath it. That is logged and the
 * screen keeps what it last showed; the read starts again the next time the screen is opened. There
 * is no loop that retries an unknown error.
 */
internal fun <T> Flow<T>.journalRead(what: String): Flow<T> =
    catch { cause ->
        if (cause is CancellationException) throw cause
        Napier.e("Couldn't $what on the watch: its storage failed after the journal opened", cause)
    }

/**
 * Something a screen shows beside the journal (the phone link, sync status, the day's activity).
 * It can never hold up the journal: if it can't be read, the screen uses [fallback] for it.
 */
internal fun <T> Flow<T>.orElse(
    fallback: T,
    what: String,
): Flow<T> =
    catch { cause ->
        if (cause is CancellationException) throw cause
        Napier.w("Couldn't read the $what on the watch; showing the screen without it", cause)
        emit(fallback)
    }

internal val FIRST_RETRY_DELAY: Duration = 500.milliseconds
internal val MAX_RETRY_DELAY: Duration = 30.seconds
private const val MAX_DOUBLINGS = 6L

/** Tries of a save or delete after a storage failure while the person waits: about 7.5 s in all. */
internal const val QUICK_ATTEMPTS = 5
