package app.logdate.client.stickerkit.contour

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MarchingSquaresTest {
    @Test
    fun `a single cell becomes a diamond starting at its top vertex`() {
        val grid = BinaryGrid(5, 5)
        grid[2, 2] = true

        assertContentEquals(intArrayOf(4, 3, 5, 4, 4, 5, 3, 4), MarchingSquares.trace(grid))
    }

    @Test
    fun `a block is traced clockwise around its edge midpoints`() {
        val grid = BinaryGrid(4, 4)
        grid[1, 1] = true
        grid[2, 1] = true
        grid[1, 2] = true
        grid[2, 2] = true

        val loop = MarchingSquares.trace(grid)

        assertContentEquals(intArrayOf(2, 1, 4, 1, 5, 2, 5, 4, 4, 5, 2, 5, 1, 4, 1, 2), loop)
        assertTrue(signedArea(loop) > 0, "clockwise on screen has a positive shoelace sum")
    }

    @Test
    fun `diagonal neighbours are traced as one loop`() {
        val grid = BinaryGrid(5, 5)
        grid[1, 1] = true
        grid[2, 2] = true

        assertEquals(16, MarchingSquares.trace(grid).size)
    }

    @Test
    fun `an empty grid has no loop`() {
        assertEquals(0, MarchingSquares.trace(BinaryGrid(4, 4)).size)
    }

    private fun signedArea(loop: IntArray): Long {
        val count = loop.size / 2
        var sum = 0L
        for (i in 0 until count) {
            val j = (i + 1) % count
            sum += loop[2 * i].toLong() * loop[2 * j + 1] - loop[2 * j].toLong() * loop[2 * i + 1]
        }
        return sum
    }
}
