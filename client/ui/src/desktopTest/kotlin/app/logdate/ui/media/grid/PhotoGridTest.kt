@file:OptIn(ExperimentalTestApi::class)

package app.logdate.ui.media.grid

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.client.media.MediaSizeReader
import app.logdate.client.media.MediaSizes
import app.logdate.client.media.MediaToMeasure
import app.logdate.client.repository.media.MediaPixelSize
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Photos keep their shapes in every grid of the app, whatever else shares the grid with them. */
class PhotoGridTest {
    private val shapes = listOf(0.75f, 1.5f, 1f, 0.56f, 1.78f, 1.33f)

    private fun ComposeUiTest.bounds(tag: String): Rect = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.showGrid(
        padding: PaddingValues = PaddingValues(),
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) = setContent {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            MaterialTheme {
                PhotoGrid(contentPadding = padding) {
                    wide("title") { Box(Modifier.height(20.dp).fillMaxSize().testTag("title")) }
                    photos(shapes.indices.toList(), key = { it }, shape = { shapes[it] }) { index, modifier, _ ->
                        PhotoTile(modifier.testTag("photo$index")) {}
                    }
                    cards(listOf("a", "b", "c"), key = { it }, columns = 2) { name, modifier ->
                        Box(modifier.height(40.dp).testTag("card-$name"))
                    }
                }
            }
        }
    }

    @Test
    fun `photos keep their shapes and fill the width between the paddings`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            showGrid(PaddingValues(horizontal = 16.dp))

            val photos = shapes.indices.map { bounds("photo$it") }

            photos.zip(shapes).forEach { (photo, shape) ->
                assertTrue(abs(photo.width - photo.height * shape) <= 4f, "$photo should be $shape wide for its height")
            }
            assertEquals(16f, photos.first().left)
            assertEquals(411f - 16f, photos.filter { it.top == photos.first().top }.maxOf { it.right })
        }

    @Test
    fun `cards share a row evenly`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            showGrid()

            val (a, b, c) = listOf("a", "b", "c").map { bounds("card-$it") }

            assertEquals(a.width, b.width)
            assertEquals(a.top, b.top)
            assertEquals(4f, b.left - a.right)
            assertTrue(c.top > a.top)
            assertEquals(a.width, c.width)
        }

    @Test
    fun `rows start at the right when the language does`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            showGrid(direction = LayoutDirection.Rtl)

            assertEquals(411f, bounds("photo0").right)
            assertTrue(bounds("photo1").right < bounds("photo0").left)
        }

    @Test
    fun `photos that don't fit in a card are counted on the last one`() =
        runDesktopComposeUiTest(width = 400, height = 891) {
            val counts = mutableMapOf<Int, Int>()
            setContent {
                MaterialTheme {
                    Box(Modifier.width(300.dp)) {
                        PhotoRows(List(20) { it }, key = { it }, shape = { 1f }, photoHeight = 72.dp, maxRows = 1) { index, _, hidden ->
                            counts[index] = hidden
                            PhotoTile(Modifier.testTag("photo")) {}
                        }
                    }
                }
            }
            val shown = onAllNodesWithTag("photo").fetchSemanticsNodes()

            assertEquals(1, shown.map { it.boundsInRoot.top }.distinct().size)
            assertEquals(300f, shown.maxOf { it.boundsInRoot.right })
            assertEquals(20 - shown.size, counts[shown.lastIndex])
            assertTrue(counts.filterKeys { it != shown.lastIndex }.values.all { it == 0 })
        }

    @Test
    fun `a card with all its photos counts nothing`() =
        runDesktopComposeUiTest(width = 400, height = 891) {
            val counts = mutableListOf<Int>()
            setContent {
                MaterialTheme {
                    PhotoRows(listOf(1, 2), key = { it }, shape = { 0.75f }, photoHeight = 72.dp, maxRows = 1) { _, _, hidden ->
                        counts += hidden
                        PhotoTile(Modifier.size(1.dp)) {}
                    }
                }
            }
            waitForIdle()

            assertEquals(setOf(0), counts.toSet())
        }

    @Test
    fun `a grid waits for its shapes a moment and then stays while more photos load`() =
        runDesktopComposeUiTest(width = 400, height = 891) {
            val sizes =
                MediaSizes(
                    object : MediaSizeReader {
                        override suspend fun readSize(
                            reference: String,
                            isVideo: Boolean,
                        ): MediaPixelSize? {
                            delay(if (reference == "slow") 60_000 else 100)
                            return MediaPixelSize(300, 400).takeUnless { reference == "missing" }
                        }
                    },
                )
            var media by mutableStateOf(emptyList<MediaToMeasure>())
            lateinit var shown: PhotoShapes
            mainClock.autoAdvance = false
            setContent {
                CompositionLocalProvider(LocalMediaSizes provides sizes) { shown = rememberPhotoShapes(media) }
            }
            mainClock.advanceTimeBy(1_000)

            media = listOf(MediaToMeasure("photo", false), MediaToMeasure("missing", false))
            mainClock.advanceTimeBy(32)
            assertFalse(shown.isReady)
            mainClock.advanceTimeBy(200)
            assertTrue(shown.isReady)
            assertEquals(0.75f, shown.shapeOf("photo"))
            assertNull(shown.shapeOf("missing"))

            media = media + MediaToMeasure("slow", false)
            mainClock.advanceTimeBy(32)
            assertTrue(shown.isReady)
        }
}
