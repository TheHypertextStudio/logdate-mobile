package app.logdate.client.stickerkit.contour

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChaikinTest {
    private val square = intArrayOf(0, 0, 4, 0, 4, 4, 0, 4)

    @Test
    fun `one pass cuts every corner at a quarter and three quarters`() {
        assertContentEquals(
            intArrayOf(4, 0, 12, 0, 16, 4, 16, 12, 12, 16, 4, 16, 0, 12, 0, 4),
            Chaikin.pass(square),
        )
    }

    @Test
    fun `two passes quadruple the points and scale coordinates by 16`() {
        val smooth = Chaikin.smooth(square)

        assertEquals(32, smooth.size)
        assertTrue(smooth.all { it in 0..4 * Chaikin.SCALE })
    }

    @Test
    fun `fewer than three points are returned unchanged`() {
        assertContentEquals(intArrayOf(1, 2, 3, 4), Chaikin.smooth(intArrayOf(1, 2, 3, 4)))
    }
}
