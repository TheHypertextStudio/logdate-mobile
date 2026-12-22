package app.logdate.feature.postcards

import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.ElementSize
import app.logdate.feature.postcards.model.ElementTransform
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.slideOf
import app.logdate.feature.postcards.model.withSlideAfter
import app.logdate.feature.postcards.model.withSlideMoved
import app.logdate.feature.postcards.model.withoutSlide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

class SlideEditingTest {
    private val size: (CanvasElement) -> ElementSize = { ElementSize(100f, 40f) }

    /** Three slides holding the words "0", "1" and "2". */
    private val document =
        PostcardDocument(
            id = Uuid.random(),
            title = "",
            createdAt = Instant.fromEpochSeconds(0),
            modifiedAt = Instant.fromEpochSeconds(0),
            frame = CanvasFrame.carousel(slideCount = 3),
            elements = List(3) { words("$it", x = it * CanvasFrame.SLIDE_WIDTH + 50f) },
        )

    @Test
    fun `an item belongs to the slide its center is on`() {
        assertEquals(0, document.slideOf(words("a", x = 300f), size))
        assertEquals(1, document.slideOf(words("a", x = 320f), size))
    }

    @Test
    fun `a new slide pushes later slides along`() {
        assertEquals(listOf("0" to 0, "1" to 2, "2" to 3), document.withSlideAfter(0, size).slides())
    }

    @Test
    fun `removing a slide removes what is on it and closes the gap`() {
        assertEquals(listOf("0" to 0, "2" to 1), document.withoutSlide(1, size).slides())
    }

    @Test
    fun `a carousel keeps two slides`() {
        val two = document.withoutSlide(2, size)

        assertEquals(two, two.withoutSlide(0, size))
    }

    @Test
    fun `a slide moves forward and back with what is on it`() {
        assertEquals(listOf("0" to 2, "1" to 0, "2" to 1), document.withSlideMoved(0, 2, size).slides())
        assertEquals(listOf("0" to 1, "1" to 2, "2" to 0), document.withSlideMoved(2, 0, size).slides())
    }

    @Test
    fun `an item keeps its place on the slide when the slide moves`() {
        val moved = document.withSlideMoved(0, 2, size).elements.first()

        assertEquals(50f, moved.transform.x - 2 * CanvasFrame.SLIDE_WIDTH)
    }

    private fun PostcardDocument.slides() = elements.map { (it as CanvasElement.Text).content to slideOf(it, size) }

    private fun words(
        content: String,
        x: Float,
    ) = CanvasElement.Text(Uuid.random(), content, "caveat", "#333333", 24f, transform = ElementTransform(x = x))
}
