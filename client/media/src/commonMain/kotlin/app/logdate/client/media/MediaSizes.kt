package app.logdate.client.media

import app.logdate.client.repository.media.MediaPixelSize
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** A photo or video whose size a grid needs. */
data class MediaToMeasure(
    val reference: String,
    val isVideo: Boolean,
)

/**
 * The sizes of photos and videos read since the app started, shared by every grid, so opening
 * another screen with the same photos opens none of their files again.
 *
 * Only the [limit] sizes read last are kept.
 */
class MediaSizes(
    private val reader: MediaSizeReader,
    private val limit: Int = MOST_KEPT,
) {
    private val sizes = MutableStateFlow<Map<String, MediaPixelSize?>>(emptyMap())

    /** Sizes by media reference. Null where the file couldn't be read. */
    val known: StateFlow<Map<String, MediaPixelSize?>> = sizes.asStateFlow()

    /**
     * Reads the size of each of [media] that is not known yet, and shares them all at once, so a
     * grid moves once. If this is cancelled, what was read by then is kept.
     */
    suspend fun read(media: List<MediaToMeasure>) {
        val unread = media.filterNot { it.reference in sizes.value }.distinct()
        if (unread.isEmpty()) return
        val done = MutableStateFlow<List<Pair<String, MediaPixelSize?>>>(emptyList())
        try {
            coroutineScope {
                val turns = Semaphore(FILES_AT_ONCE)
                unread.forEach { item ->
                    launch {
                        turns.withPermit {
                            val size = reader.readSize(item.reference, item.isVideo)
                            done.update { it + (item.reference to size) }
                        }
                    }
                }
            }
        } finally {
            sizes.update { it.withNewest(done.value) }
        }
    }

    /** Lets files that couldn't be read be tried again, since they may have arrived from another device. */
    fun retryUnreadable() {
        sizes.update { known -> if (null in known.values) known.filterValues { it != null } else known }
    }

    private fun Map<String, MediaPixelSize?>.withNewest(read: List<Pair<String, MediaPixelSize?>>): Map<String, MediaPixelSize?> {
        val all = this + read
        return if (all.size <= limit) all else all.entries.drop(all.size - limit).associate { it.key to it.value }
    }

    private companion object {
        const val FILES_AT_ONCE = 4

        /** More than most libraries hold, and only a few megabytes. */
        const val MOST_KEPT = 20_000
    }
}
