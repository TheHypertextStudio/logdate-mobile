package app.logdate.feature.postcards

import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.FREE_MARGIN
import app.logdate.feature.postcards.model.exportArea
import app.logdate.feature.postcards.model.reformatted
import app.logdate.feature.postcards.model.resized
import app.logdate.feature.postcards.model.withDimensions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CanvasFrameTest {
    private val content = CanvasArea(left = -20f, top = 10f, right = 580f, bottom = 410f)

    @Test
    fun `a new canvas is a free postcard and exports everything on it with a margin`() {
        val frame = CanvasFrame()

        assertTrue(frame.isFree)
        assertEquals(1, frame.imageCount)
        assertEquals(content.expandedBy(FREE_MARGIN), frame.exportArea(0, content))
    }

    @Test
    fun `giving a free postcard a size keeps everything on it inside`() {
        listOf(CanvasSize.SQUARE, CanvasSize.STORY, CanvasSize(5, 7), CanvasSize(3, 1)).forEach { size ->
            val area = CanvasFrame().resized(size, content).exportArea(0, content)

            assertEquals(size.ratio, area.width / area.height, 0.001f)
            assertTrue(area.left <= content.left && area.right >= content.right, "$size cut the sides")
            assertTrue(area.top <= content.top && area.bottom >= content.bottom, "$size cut the top or bottom")
        }
    }

    @Test
    fun `a free postcard becomes slides that reach its last item`() {
        val carousel = CanvasFrame().reformatted(CanvasFormat.CAROUSEL, content)

        assertEquals(CanvasSize.PORTRAIT, carousel.size)
        val last = carousel.exportArea(carousel.slideCount - 1, content)
        assertTrue(last.right >= content.right)
        assertTrue(carousel.top <= content.top && carousel.top + carousel.height >= content.bottom)
    }

    @Test
    fun `an empty canvas becomes a two slide portrait carousel`() {
        val carousel = CanvasFrame().reformatted(CanvasFormat.CAROUSEL, null)

        assertEquals(CanvasSize.PORTRAIT, carousel.size)
        assertEquals(2, carousel.imageCount)
        assertEquals(0.8f, carousel.width / carousel.height, 0.001f)
    }

    @Test
    fun `switching a carousel to a postcard and back restores its slides`() {
        val carousel = CanvasFrame.carousel(slideCount = 5)

        val postcard = carousel.reformatted(CanvasFormat.POSTCARD, content)

        assertEquals(1, postcard.imageCount)
        assertEquals(carousel, postcard.reformatted(CanvasFormat.CAROUSEL, content))
    }

    @Test
    fun `resizing a carousel keeps every slide's left edge`() {
        val carousel = CanvasFrame.carousel(slideCount = 5)

        val story = carousel.resized(CanvasSize.STORY, content)

        repeat(5) { assertEquals(carousel.slideLeft(it), story.slideLeft(it)) }
        assertEquals(CanvasSize.STORY.ratio, story.width / story.height, 0.001f)
        assertEquals(carousel.top + carousel.height / 2, story.top + story.height / 2, 0.01f)
    }

    @Test
    fun `a carousel is never free`() {
        val carousel = CanvasFrame.carousel()

        assertEquals(carousel, carousel.resized(null, content))
    }

    @Test
    fun `dragged edges snap to a preset and otherwise give a short custom size`() {
        val frame = CanvasFrame(size = CanvasSize.PORTRAIT)

        assertEquals(CanvasSize.SQUARE, frame.withDimensions(400f, 402f).size)
        assertEquals(CanvasSize(7, 10), frame.withDimensions(350f, 500f).size)
    }

    @Test
    fun `dragging a carousel's edges changes only its height`() {
        val carousel = CanvasFrame.carousel()

        val dragged = carousel.withDimensions(width = 900f, height = 360f)

        assertEquals(carousel.width, dragged.width)
        assertEquals(CanvasSize.SQUARE, dragged.size)
    }

    @Test
    fun `typed sizes are reduced and unusable ones are refused`() {
        assertEquals(CanvasSize.PORTRAIT, CanvasSize.of(1080, 1350))
        assertNull(CanvasSize.of(0, 5))
        assertNull(CanvasSize.of(100, 1))
    }
}
