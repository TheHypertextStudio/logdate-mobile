package app.logdate.feature.postcards

import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.LayoutPhoto
import app.logdate.feature.postcards.model.PhotoArrangement
import app.logdate.feature.postcards.model.PhotoPaper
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
        val centers = arrangement.elements.map { it.transform.x + it.width / 2 }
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
    fun `two panoramas in a row do not both run across`() {
        val looks = arrangeCarousel(photos(1.8f, 1.8f)).elements.map { it.presentation }

        assertEquals(listOf(PhotoPresentation.EdgeToEdge, PhotoPresentation.Framed), looks)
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
    fun `photos lie across the seams between slides`() {
        listOf(photos(1.5f, 1.5f, 1.5f, 1.5f), photos(1.33f, 0.75f, 1f), photos(1.5f, 1.33f), photos(0.75f, 1.5f, 1f, 0.8f, 1.5f)).forEach {
            val arrangement = arrangeCarousel(it)

            assertTrue(arrangement.printsOnSeams().isNotEmpty(), "none of ${it.map(LayoutPhoto::aspectRatio)}")
        }
    }

    @Test
    fun `a seam never cuts a photo in the middle or leaves only a sliver of it on a slide`() {
        for (count in 2..40) {
            val arrangement = arrangeCarousel(List(count) { photo(it, SHAPES[it % SHAPES.size]) })
            arrangement.printsOnSeams().forEach { (photo, seam) ->
                val share = (seam - photo.paperLeft()) / photo.paperWidth()
                val smaller = minOf(share, 1 - share)
                assertTrue(smaller in 0.1f..0.42f, "$count photos: ${photo.mediaUri} is cut at $share")
            }
        }
    }

    @Test
    fun `no photo reaches past the first or last slide`() {
        listOf(CanvasSize.PORTRAIT, CanvasSize.STORY, CanvasSize.SQUARE).forEach { size ->
            for (count in 2..40) {
                val arrangement = arrangeCarousel(List(count) { photo(it, SHAPES[it % SHAPES.size]) }, size)
                val end = arrangement.frame.width * arrangement.frame.imageCount

                arrangement.elements.forEach { photo ->
                    assertTrue(photo.paperLeft() >= -0.01f, "$count photos: ${photo.mediaUri} starts at ${photo.paperLeft()}")
                    assertTrue(photo.paperLeft() + photo.paperWidth() <= end + 0.01f, "$count photos: ${photo.mediaUri} ends past $end")
                }
            }
        }
    }

    @Test
    fun `photos that fill slides lie under the framed ones`() {
        val elements = arrangeCarousel(photos(0.75f, 1.5f, 1f, 0.8f, 0.75f, 1.8f, 1.5f)).elements.sortedBy { it.zIndex }

        val looks = elements.map { it.presentation }
        assertEquals(looks.sortedBy { it == PhotoPresentation.Framed }, looks)
        assertEquals(elements.indices.toList(), elements.map { it.zIndex })
    }

    @Test
    fun `two photos alone still make two slides`() {
        listOf(photos(1.5f, 1.5f), photos(0.75f, 0.75f), photos(0.75f, 1.5f)).forEach {
            val arrangement = arrangeCarousel(it)

            assertEquals(2, arrangement.frame.slideCount)
            assertEquals(2, arrangement.elements.size)
        }
    }

    @Test
    fun `every slide shows a photo`() {
        for (count in 2..40) {
            val arrangement = arrangeCarousel(List(count) { photo(it, SHAPES[it % SHAPES.size]) })
            val width = arrangement.frame.width

            repeat(arrangement.frame.imageCount) { slide ->
                val shown =
                    arrangement.elements.sumOf { photo ->
                        val left = maxOf(photo.paperLeft(), slide * width)
                        val right = minOf(photo.paperLeft() + photo.paperWidth(), (slide + 1) * width)
                        (right - left).coerceAtLeast(0f).toDouble()
                    }
                assertTrue(shown >= width * 0.6, "$count photos: slide $slide shows only $shown of $width")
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

    /** Framed photos that lie over a seam, each with where that seam is. */
    private fun PhotoArrangement.printsOnSeams(): List<Pair<CanvasElement.Photo, Float>> {
        val seams = (1 until frame.imageCount).map { it * frame.width }
        return elements.filter { it.presentation == PhotoPresentation.Framed }.flatMap { photo ->
            seams.filter { it > photo.paperLeft() && it < photo.paperLeft() + photo.paperWidth() }.map { photo to it }
        }
    }

    private fun CanvasElement.Photo.paperLeft() = transform.x

    private fun CanvasElement.Photo.paperWidth() =
        if (presentation == PhotoPresentation.Framed) width + 2 * PhotoPaper.around(width).border else width

    private fun photos(vararg ratios: Float) = ratios.mapIndexed { index, ratio -> photo(index, ratio) }

    private fun photo(
        index: Int,
        ratio: Float,
    ) = LayoutPhoto(mediaUri = "photo-$index", momentRef = Uuid.random(), aspectRatio = ratio)

    private companion object {
        val SHAPES = listOf(1.5f, 0.75f, 1.33f, 1f, 1.5f, 1.5f, 0.8f, 1.78f)
    }
}
