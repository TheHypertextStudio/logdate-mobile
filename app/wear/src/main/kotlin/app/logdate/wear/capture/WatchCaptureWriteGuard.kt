package app.logdate.wear.capture

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException

/** Serializes local capture persistence with erasure of a removed watch. */
interface WatchCaptureWriteGuard {
    suspend fun <T> write(block: suspend () -> T): T

    object Unrestricted : WatchCaptureWriteGuard {
        override suspend fun <T> write(block: suspend () -> T): T = block()
    }
}

/**
 * A capture refused because this watch is being removed. It is not a failure to retry: the removal
 * erases the watch's captures, so the capture is dropped.
 */
class WatchRemovedException : IllegalStateException("This watch is being removed; finish removal before capturing")

/**
 * Reads something a capture records alongside its content (the place, the activity). These are
 * extras: a failure to read one is logged and the capture saves without it.
 */
internal suspend fun <T> extraOrNull(
    what: String,
    read: suspend () -> T?,
): T? =
    try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Napier.w("Couldn't read the $what for a capture; saving without it", e)
        null
    }
