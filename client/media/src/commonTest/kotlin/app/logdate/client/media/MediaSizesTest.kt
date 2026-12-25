package app.logdate.client.media

import app.logdate.client.repository.media.MediaPixelSize
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Every grid shares one set of sizes, so no file is opened twice. */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaSizesTest {
    private val opened = mutableListOf<String>()
    private var unreadable = setOf<String>()
    private var slow = setOf<String>()
    private val reader =
        object : MediaSizeReader {
            override suspend fun readSize(
                reference: String,
                isVideo: Boolean,
            ): MediaPixelSize? {
                opened += reference
                delay(if (reference in slow) 10_000 else 1)
                return MediaPixelSize(3000, 4000).takeUnless { reference in unreadable }
            }
        }

    private fun photos(vararg names: String) = names.map { MediaToMeasure(it, isVideo = false) }

    @Test
    fun `a file is opened once however many grids show it`() =
        runTest {
            val sizes = MediaSizes(reader)

            sizes.read(photos("a", "b", "a"))
            sizes.read(photos("b", "c"))

            assertEquals(listOf("a", "b", "c"), opened)
            assertEquals(setOf("a", "b", "c"), sizes.known.value.keys)
        }

    @Test
    fun `a file that can't be read is tried again only when asked`() =
        runTest {
            val sizes = MediaSizes(reader)
            unreadable = setOf("a")
            sizes.read(photos("a", "b"))
            sizes.read(photos("a"))
            assertEquals(listOf("a", "b"), opened)

            unreadable = emptySet()
            sizes.retryUnreadable()
            sizes.read(photos("a", "b"))

            assertEquals(listOf("a", "b", "a"), opened)
            assertEquals(MediaPixelSize(3000, 4000), sizes.known.value["a"])
        }

    @Test
    fun `leaving a screen keeps what was read by then`() =
        runTest {
            val sizes = MediaSizes(reader)
            slow = setOf("b")
            val reading = launch { sizes.read(photos("a", "b")) }
            advanceTimeBy(100)
            reading.cancel()
            reading.join()

            assertEquals(setOf("a"), sizes.known.value.keys)
        }

    @Test
    fun `only the sizes read last are kept`() =
        runTest {
            val sizes = MediaSizes(reader, limit = 2)

            sizes.read(photos("a", "b"))
            sizes.read(photos("c"))

            assertEquals(setOf("b", "c"), sizes.known.value.keys)
        }
}
