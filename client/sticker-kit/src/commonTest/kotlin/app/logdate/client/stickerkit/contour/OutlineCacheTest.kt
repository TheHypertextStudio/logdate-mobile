package app.logdate.client.stickerkit.contour

import app.logdate.client.stickerkit.AlphaMask
import app.logdate.client.stickerkit.ContourFixtures
import app.logdate.client.stickerkit.StickerContour
import app.logdate.client.stickerkit.cacheIdentity
import app.logdate.shared.model.stickers.StickerArtwork
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OutlineCacheTest {
    private val square = ContourFixtures.mask(40, 40) { x, y -> x in 10..29 && y in 10..29 }
    private val disk = ContourFixtures.mask(40, 40) { x, y -> ContourFixtures.inDisk(x, y, 20, 20, 12) }

    @Test
    fun `a repeated key computes the outline once`() =
        runTest {
            val cache = OutlineCache()
            var reads = 0

            val first = cache.getOrCompute("abc", 4) { reads++.let { square } }
            val second = cache.getOrCompute("abc", 4) { reads++.let { square } }

            assertEquals(1, reads)
            assertSame(first, second)
        }

    @Test
    fun `a different width bucket computes again`() =
        runTest {
            val cache = OutlineCache()
            var reads = 0

            cache.getOrCompute("abc", 4) { reads++.let { square } }
            cache.getOrCompute("abc", 8) { reads++.let { square } }

            assertEquals(2, reads)
        }

    @Test
    fun `the least recently used entry is evicted first`() =
        runTest {
            val cache = OutlineCache(maxEntries = 2)
            var reads = 0
            val load: suspend () -> AlphaMask = { reads++.let { square } }

            cache.getOrCompute("a", 4, load)
            cache.getOrCompute("b", 4, load)
            cache.getOrCompute("a", 4, load)
            cache.getOrCompute("c", 4, load)
            cache.getOrCompute("a", 4, load)
            cache.getOrCompute("b", 4, load)

            assertEquals(4, reads)
        }

    @Test
    fun `the bucket width is what gets computed`() =
        runTest {
            val outline = OutlineCache().getOrCompute("abc", 4) { square }

            assertContentEquals(StickerContour.compute(square, 0.04f).points, outline.points)
        }

    @Test
    fun `bucket eight is computed at eight hundredths of the long edge`() =
        runTest {
            val outline = OutlineCache().getOrCompute("abc", 8) { square }

            assertContentEquals(StickerContour.compute(square, 0.08f).points, outline.points)
        }

    @Test
    fun `a mask that fails to load caches nothing`() =
        runTest {
            val cache = OutlineCache()
            var reads = 0

            assertFailsWith<IllegalStateException> { cache.getOrCompute("abc", 4) { error("no pixels") } }
            val outline = cache.getOrCompute("abc", 4) { reads++.let { square } }

            assertEquals(1, reads)
            assertContentEquals(StickerContour.compute(square, 0.04f).points, outline.points)
        }

    @Test
    fun `a cache must hold at least one entry`() {
        for (maxEntries in listOf(0, -1)) {
            val error = assertFailsWith<IllegalArgumentException> { OutlineCache(maxEntries) }

            assertTrue(error.message.orEmpty().contains("$maxEntries"), "message names the size $maxEntries")
        }
    }

    @Test
    fun `migrated artworks with different URIs never share an outline`() =
        runTest {
            val cache = OutlineCache()
            val one = StickerArtwork("file:///one.jpg", "", 0, 0)
            val two = StickerArtwork("file:///two.jpg", "", 0, 0)

            val first = cache.getOrCompute(one.cacheIdentity(), 4) { square }
            val second = cache.getOrCompute(two.cacheIdentity(), 4) { disk }

            assertContentEquals(StickerContour.compute(square, 0.04f).points, first.points)
            assertContentEquals(StickerContour.compute(disk, 0.04f).points, second.points)
        }

    @Test
    fun `width buckets are hundredths of the long edge`() {
        assertEquals(4, OutlineCache.widthBucket(0.04f))
        assertEquals(4, OutlineCache.widthBucket(0.041f))
        assertEquals(5, OutlineCache.widthBucket(0.046f))
        assertEquals(0, OutlineCache.widthBucket(-1f))
        assertEquals(0, OutlineCache.widthBucket(Float.NaN))
        assertEquals(25, OutlineCache.widthBucket(3f))
    }
}
