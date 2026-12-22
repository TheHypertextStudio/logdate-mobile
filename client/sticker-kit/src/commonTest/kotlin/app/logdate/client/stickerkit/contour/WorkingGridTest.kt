package app.logdate.client.stickerkit.contour

import app.logdate.client.stickerkit.AlphaMask
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkingGridTest {
    @Test
    fun `factor fits the long edge within 256 cells`() {
        assertEquals(1, WorkingGrid.factorFor(256, 100))
        assertEquals(2, WorkingGrid.factorFor(257, 100))
        assertEquals(4, WorkingGrid.factorFor(300, 1024))
        assertEquals(1, WorkingGrid.factorFor(0, 0))
    }

    @Test
    fun `a lone opaque pixel survives the reduction`() {
        val mask = AlphaMask.empty(1024, 512)
        mask.alpha[511 * 1024 + 1023] = 255.toByte()

        val working = WorkingGrid.from(mask, factor = 4, padding = 3)

        assertEquals(256 + 6, working.grid.width)
        assertEquals(128 + 6, working.grid.height)
        assertEquals(1, working.grid.filledCount())
        assertTrue(working.grid[255 + 3, 127 + 3])
    }

    @Test
    fun `alpha below half is empty and alpha at half is filled`() {
        val mask = AlphaMask(2, 1, byteArrayOf(127, 128.toByte()))

        val working = WorkingGrid.from(mask, factor = 1, padding = 0)

        assertFalse(working.grid[0, 0])
        assertTrue(working.grid[1, 0])
    }

    @Test
    fun `padding cells stay empty`() {
        val mask = AlphaMask(2, 2, ByteArray(4) { 255.toByte() })

        val working = WorkingGrid.from(mask, factor = 1, padding = 2)

        assertEquals(4, working.grid.filledCount())
        for (x in 0 until working.grid.width) {
            assertFalse(working.grid[x, 0])
            assertFalse(working.grid[x, working.grid.height - 1])
        }
    }
}
