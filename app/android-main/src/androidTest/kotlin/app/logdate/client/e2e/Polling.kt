package app.logdate.client.e2e

import kotlinx.coroutines.delay

/**
 * Calls [attempt] until it returns a value, pausing [intervalMillis] between attempts, and returns
 * that value. Callers bound the wait with `withTimeout`.
 */
internal suspend inline fun <T : Any> pollUntilNotNull(
    intervalMillis: Long,
    attempt: () -> T?,
): T {
    while (true) {
        attempt()?.let { return it }
        delay(intervalMillis)
    }
}
