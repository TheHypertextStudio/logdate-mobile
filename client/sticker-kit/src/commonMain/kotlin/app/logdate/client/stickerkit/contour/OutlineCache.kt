package app.logdate.client.stickerkit.contour

import app.logdate.client.stickerkit.AlphaMask
import app.logdate.client.stickerkit.StickerContour
import app.logdate.client.stickerkit.StickerOutline
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

/**
 * Recently computed outlines keyed by artwork identity (see `StickerArtwork.cacheIdentity`),
 * outline-width bucket (hundredths of the long edge) and [StickerContour.ALGORITHM_VERSION];
 * the least recently used entry leaves first.
 *
 * Memory only: grids, shares and exports show baked images, which have their own disk cache,
 * so live outlines are needed for the few stickers on a detail or maker screen at a time.
 */
internal class OutlineCache(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    private data class Key(
        val artworkIdentity: String,
        val widthBucket: Int,
        val algorithmVersion: Int,
    )

    init {
        require(maxEntries > 0) { "An outline cache needs room for at least 1 entry, but maxEntries was $maxEntries" }
    }

    private val mutex = Mutex()
    private val entries = LinkedHashMap<Key, StickerOutline>()

    /**
     * The outline for [artworkIdentity] at [widthBucket], reading [mask] only on a miss. The
     * outline is computed at the bucket's width, so equal keys always hold equal outlines. Two
     * callers that miss at once may both compute; they get the same result.
     */
    suspend fun getOrCompute(
        artworkIdentity: String,
        widthBucket: Int,
        mask: suspend () -> AlphaMask,
    ): StickerOutline {
        val key = Key(artworkIdentity, widthBucket, StickerContour.ALGORITHM_VERSION)
        val hit = mutex.withLock { entries.remove(key)?.also { entries[key] = it } }
        if (hit != null) return hit
        val outline = StickerContour.compute(mask(), bucketWidth(widthBucket))
        mutex.withLock {
            entries.remove(key)
            entries[key] = outline
            while (entries.size > maxEntries) entries.remove(entries.keys.first())
        }
        return outline
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES: Int = 128
        private const val BUCKETS_PER_UNIT: Float = 100f

        /** The one cache shared by every `StickerImage` and the baker. */
        val Shared: OutlineCache = OutlineCache()

        fun widthBucket(outlineWidth: Float): Int {
            if (outlineWidth.isNaN()) return 0
            return (outlineWidth.coerceIn(0f, OutlineRadii.MAX_FRACTION) * BUCKETS_PER_UNIT).roundToInt()
        }

        /** The outline width, as a fraction of the long edge, that an outline in [widthBucket] is computed at. */
        fun bucketWidth(widthBucket: Int): Float = widthBucket / BUCKETS_PER_UNIT
    }
}
