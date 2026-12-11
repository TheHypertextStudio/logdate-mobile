package app.logdate.wear.storage

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** How much free space the watch keeps for moments, and when it counts as almost full. */
object WatchStorage {
    /** Kept free for new recordings: audio fetched for playback never takes it. */
    const val RESERVED_BYTES = 200L * 1024 * 1024

    /** Under this much free space, storage is almost full. */
    const val ALMOST_FULL_BYTES = RESERVED_BYTES + 100L * 1024 * 1024

    /** Releasing delivered audio stops once this much space is free. */
    const val ENOUGH_FREE_BYTES = RESERVED_BYTES + 300L * 1024 * 1024

    /** Whether storage is almost full, read again every [every] while collected. */
    fun almostFull(
        freeBytes: suspend () -> Long,
        every: Duration = 1.minutes,
    ): Flow<Boolean> =
        flow {
            while (true) {
                // The storage checker reads 0 when free space can't be read; that isn't a full watch.
                emit(freeBytes() in 1 until ALMOST_FULL_BYTES)
                delay(every)
            }
        }.distinctUntilChanged()
}
