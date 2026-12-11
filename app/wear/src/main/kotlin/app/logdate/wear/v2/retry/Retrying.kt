package app.logdate.wear.v2.retry

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen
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
 * Keeps a watch screen's read going. A failure is logged and the read starts again after a growing
 * wait, so the screen stays on what it last showed (or its loading state) instead of an error the
 * person can't do anything about.
 */
internal fun <T> Flow<T>.retryingForever(what: String): Flow<T> =
    retryWhen { cause, attempt ->
        if (cause is CancellationException) return@retryWhen false
        Napier.e("Couldn't $what on the watch; trying again", cause)
        delay(retryDelay(attempt))
        true
    }

/**
 * Runs [block] until it returns true, trying [attempts] times with a growing wait between tries.
 * True once it worked.
 */
internal suspend fun retrying(
    what: String,
    attempts: Int = QUICK_ATTEMPTS,
    block: suspend () -> Boolean,
): Boolean {
    repeat(attempts) { attempt ->
        val done =
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Napier.e("Couldn't $what on the watch (try ${attempt + 1} of $attempts)", error)
                false
            }
        if (done) return true
        if (attempt < attempts - 1) delay(retryDelay(attempt.toLong()))
    }
    return false
}

internal val FIRST_RETRY_DELAY: Duration = 500.milliseconds
internal val MAX_RETRY_DELAY: Duration = 30.seconds
private const val MAX_DOUBLINGS = 6L

/** Tries a save or delete gets while the person waits: about 7.5 s in all. */
internal const val QUICK_ATTEMPTS = 5
