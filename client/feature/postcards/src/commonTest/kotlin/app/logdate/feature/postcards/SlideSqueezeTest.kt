package app.logdate.feature.postcards

import app.logdate.feature.postcards.ui.SlideSqueeze
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SlideSqueezeTest {
    private val squeeze = SlideSqueeze()

    @Test
    fun `slides follow the fingers and join once they are close enough`() {
        assertFalse(squeeze.pinch(0.9f))
        assertTrue(squeeze.spread in 0.6f..0.99f)

        assertTrue(squeeze.pinch(0.7f), "It ticks where letting go starts to join them")
        squeeze.release()

        assertTrue(squeeze.isTogether)
        assertEquals(0f, squeeze.spread)
    }

    @Test
    fun `slides pinched only a little go back apart`() {
        squeeze.pinch(0.9f)
        squeeze.release()

        assertFalse(squeeze.isTogether)
        assertEquals(1f, squeeze.spread)
    }

    @Test
    fun `spreading the fingers takes joined slides apart`() {
        squeeze.isTogether = true

        assertTrue(squeeze.pinch(2f))
        squeeze.release()

        assertEquals(1f, squeeze.spread)
    }
}
