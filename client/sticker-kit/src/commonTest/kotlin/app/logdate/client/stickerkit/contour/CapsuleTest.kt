package app.logdate.client.stickerkit.contour

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CapsuleTest {
    @Test
    fun `fills cells within the radius of the segment`() {
        val grid = BinaryGrid(12, 6)

        Capsule.fill(grid, Link(2, 2, 8, 2), radius = 1)

        assertTrue(grid[5, 3])
        assertFalse(grid[5, 4])
        assertTrue(grid[1, 2])
        assertFalse(grid[1, 1])
        assertTrue(grid[9, 2])
        assertFalse(grid[10, 2])
    }

    @Test
    fun `diagonal segments use the perpendicular distance`() {
        val grid = BinaryGrid(12, 12)

        Capsule.fill(grid, Link(2, 2, 9, 9), radius = 1)

        assertTrue(grid[5, 5])
        assertTrue(grid[6, 5])
        assertFalse(grid[7, 5])
    }

    @Test
    fun `the outermost ring of the grid stays empty`() {
        val grid = BinaryGrid(6, 6)

        Capsule.fill(grid, Link(1, 1, 4, 1), radius = 2)

        for (x in 0 until 6) assertFalse(grid[x, 0])
        assertTrue(grid[2, 1])
    }
}
