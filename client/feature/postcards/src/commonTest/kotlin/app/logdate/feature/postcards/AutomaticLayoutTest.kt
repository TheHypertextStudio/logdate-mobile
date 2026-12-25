package app.logdate.feature.postcards

import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.LayoutPhoto
import app.logdate.feature.postcards.model.arrangeCarousel
import app.logdate.feature.postcards.model.arrangeOnePerSlide
import app.logdate.feature.postcards.model.arrangePostcard
import app.logdate.shared.model.PhotoPresentation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class AutomaticLayoutTest {
    @Test
    fun `photos keep their order across slides`() {
        val arrangement = arrangeCarousel(photos(1.5f, 0.75f, 0.75f, 1f, 1.5f, 0.8f, 0.75f))

        assertEquals(List(7) { "photo-$it" }, arrangement.elements.map { it.mediaUri })
        val centers = arrangement.elements.map { arrangement.frame.slideAt(it.transform.x + it.width / 4) ?: -1 }
        assertEquals(centers.sorted(), centers)
    }

    @Test
    fun `a panorama runs across two slides`() {
        val arrangement = arrangeCarousel(photos(1.8f, 0.75f))
        val wide = arrangement.elements.first()

        assertEquals(2 * arrangement.frame.width, wide.width)
        assertEquals(PhotoPresentation.EdgeToEdge, wide.presentation)
        assertEquals(3, arrangement.frame.slideCount)
    }

    @Test
    fun `an ordinary wide photo is never cut by a seam`() {
        arrangeCarousel(
            photos(1.33f, 1.5f, 1.33f, 1.5f, 1.33f),
        ).elements.forEach { assertEquals(PhotoPresentation.Framed, it.presentation) }
    }

    @Test
    fun `two panoramas in a row do not both run across`() {
        val widths = arrangeCarousel(photos(1.8f, 1.8f)).elements.map { it.width }

        assertTrue(widths[0] > CanvasFrame.SLIDE_WIDTH)
        assertTrue(widths[1] < CanvasFrame.SLIDE_WIDTH)
    }

    @Test
    fun `every photo up to forty is placed in at most twenty slides`() {
        for (count in 1..40) {
            val arrangement = arrangeCarousel(List(count) { photo(it, if (it % 3 == 0) 1.8f else 0.75f) })

            assertEquals(count, arrangement.elements.size, "with $count photos")
            assertTrue(arrangement.leftOut.isEmpty(), "with $count photos")
            assertTrue(arrangement.frame.slideCount in 2..20, "with $count photos")
        }
    }

    @Test
    fun `photos past forty are reported instead of dropped quietly`() {
        val arrangement = arrangeCarousel(List(43) { photo(it, 1f) })

        assertEquals(listOf("photo-40", "photo-41", "photo-42"), arrangement.leftOut.map { it.mediaUri })
    }

    @Test
    fun `framed photos keep their real shape`() {
        val framed =
            arrangeCarousel(photos(0.75f, 1.2f, 0.6f, 1f)).elements.filter { it.presentation == PhotoPresentation.Framed } +
                arrangePostcard(photos(0.75f, 1.5f)).elements

        val ratios = mapOf("photo-0" to 0.75f, "photo-1" to null, "photo-2" to 0.6f, "photo-3" to 1f)
        framed.forEach { photo -> ratios[photo.mediaUri]?.let { assertEquals(it, photo.width / photo.height, 0.001f) } }
        assertTrue(framed.isNotEmpty())
    }

    @Test
    fun `framed photos stay on their own slide`() {
        listOf(CanvasSize.PORTRAIT, CanvasSize.STORY, CanvasSize.SQUARE).forEach { size ->
            val arrangement = arrangeCarousel(photos(0.75f, 1.5f, 1.5f, 0.5f, 1f, 0.75f, 1f, 1f), size)

            arrangement.elements.filter { it.presentation == PhotoPresentation.Framed }.forEach { photo ->
                assertEquals(
                    arrangement.frame.slideAt(photo.transform.x),
                    arrangement.frame.slideAt(photo.transform.x + photo.width),
                    "$size cut ${photo.mediaUri}",
                )
            }
        }
    }

    @Test
    fun `wide photos share a slide before one gets a slide to itself`() {
        val arrangement = arrangeCarousel(photos(1.33f, 1.5f, 1.33f, 1.5f, 1.33f, 1.5f))

        val perSlide =
            arrangement.elements
                .groupBy { arrangement.frame.slideAt(it.transform.x) }
                .values
                .map { it.size }
        assertEquals(listOf(2, 1, 2, 1), perSlide)
    }

    @Test
    fun `two wide photos alone still make two slides`() {
        val arrangement = arrangeCarousel(photos(1.5f, 1.5f))

        assertEquals(listOf(0, 1), arrangement.elements.map { arrangement.frame.slideAt(it.transform.x) })
    }

    @Test
    fun `framed photos reach across most of their slide`() {
        listOf(photos(1.5f, 1.5f, 1.5f), photos(1.33f, 1.33f), photos(0.75f, 0.75f, 0.75f, 0.75f)).forEach { photos ->
            val arrangement = arrangeCarousel(photos)

            arrangement.elements
                .filter { it.presentation == PhotoPresentation.Framed }
                .groupBy { arrangement.frame.slideAt(it.transform.x) }
                .values
                .forEach { onSlide ->
                    val left = onSlide.minOf { it.transform.x }
                    val right = onSlide.maxOf { it.transform.x + it.width }
                    assertTrue(right - left >= arrangement.frame.width * 0.75f, "only ${right - left} of ${arrangement.frame.width}")
                }
        }
    }

    @Test
    fun `one per slide fills each slide and carries captions`() {
        val arrangement = arrangeOnePerSlide(listOf(photo(0, 1.5f).copy(caption = "January"), photo(1, 0.75f)))

        assertEquals(2, arrangement.frame.slideCount)
        assertEquals(listOf("January", ""), arrangement.elements.map { it.caption })
        arrangement.elements.forEach { assertEquals(arrangement.frame.width, it.width) }
    }

    @Test
    fun `a photo with no known shape is laid out as a square`() {
        val photo = arrangePostcard(listOf(photo(0, Float.NaN))).elements.single()

        assertEquals(photo.width, photo.height)
    }

    @Test
    fun `a postcard is taller than wide and reads down in photo order`() {
        for (count in 2..9) {
            val placed = arrangePostcard(List(count) { photo(it, 1.33f) }).elements
            val width = placed.maxOf { it.transform.x + it.width } - placed.minOf { it.transform.x }
            val height = placed.maxOf { it.transform.y + it.height } - placed.minOf { it.transform.y }

            assertEquals(count, placed.size)
            assertTrue(height > width, "$count photos made $width by $height")
            assertEquals(placed, placed.sortedBy { it.transform.y }, "with $count photos")
        }
    }

    @Test
    fun `drawing order follows photo order`() {
        val elements: List<CanvasElement> = arrangePostcard(photos(1f, 1f, 1f, 1f)).elements

        assertEquals(listOf(0, 1, 2, 3), elements.map { it.zIndex })
    }

    private fun photos(vararg ratios: Float) = ratios.mapIndexed { index, ratio -> photo(index, ratio) }

    private fun photo(
        index: Int,
        ratio: Float,
    ) = LayoutPhoto(mediaUri = "photo-$index", momentRef = Uuid.random(), aspectRatio = ratio)
}
