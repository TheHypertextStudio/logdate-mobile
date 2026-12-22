package app.logdate.client.stickerkit.contour

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HolesTest {
    @Test
    fun `an enclosed hole is filled`() {
        val grid = ring()

        Holes.fill(grid)

        for (y in 1..5) {
            for (x in 1..5) assertTrue(grid[x, y], "cell $x $y")
        }
        assertFalse(grid[0, 0])
    }

    @Test
    fun `a gap to the outside leaves the inside empty`() {
        val grid = ring()
        grid[3, 1] = false

        Holes.fill(grid)

        assertFalse(grid[3, 2])
        assertFalse(grid[3, 3])
    }

    @Test
    fun `a corner-only gap still counts as enclosed`() {
        val grid = ring()
        grid[1, 1] = false

        Holes.fill(grid)

        assertTrue(grid[2, 2])
        assertFalse(grid[1, 1])
    }

    private fun ring(): BinaryGrid {
        val grid = BinaryGrid(7, 7)
        for (y in 1..5) {
            for (x in 1..5) grid[x, y] = x == 1 || x == 5 || y == 1 || y == 5
        }
        return grid
    }
}
