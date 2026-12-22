package app.logdate.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReadableColorTest {
    private val colors =
        (0..255 step 51).flatMap { red -> (0..255 step 51).flatMap { green -> (0..255 step 51).map { blue -> Color(red, green, blue) } } }

    @Test
    fun `black or white is readable on every color`() {
        val unreadable = colors.filter { readableInkOn(it).contrastWith(it) < MIN_TEXT_CONTRAST }
        assertTrue(unreadable.isEmpty(), "Too faint on $unreadable")
    }

    @Test
    fun `any color becomes readable on any background`() {
        val unreadable =
            colors.flatMap { ink -> colors.map { ink to it } }.filter { (ink, paper) ->
                ink.readableOn(paper).contrastWith(paper) <
                    MIN_TEXT_CONTRAST
            }
        assertTrue(unreadable.isEmpty(), "Too faint: ${unreadable.take(5)}")
    }

    @Test
    fun `a color that is already readable stays the same`() {
        assertEquals(Color.Blue, Color.Blue.readableOn(Color.White))
    }
}
