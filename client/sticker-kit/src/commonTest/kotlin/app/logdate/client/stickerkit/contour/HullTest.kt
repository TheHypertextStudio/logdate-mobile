package app.logdate.client.stickerkit.contour

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HullTest {
    @Test
    fun `the hull of three corners fills the triangle between them`() {
        val grid = BinaryGrid(14, 10)
        grid[2, 2] = true
        grid[2, 8] = true
        grid[8, 8] = true

        Hull.fill(grid)

        assertTrue(grid[4, 6])
        assertTrue(grid[5, 5], "cell on the diagonal edge")
        assertFalse(grid[6, 4])
        assertFalse(grid[8, 2])
        assertFalse(grid[9, 8])
        assertTrue(grid[2, 2] && grid[2, 8] && grid[8, 8])
    }

    @Test
    fun `cells exactly on a shallow edge are included and cells above it are not`() {
        val grid = BinaryGrid(14, 10)
        grid[1, 1] = true
        grid[9, 5] = true
        grid[1, 5] = true

        Hull.fill(grid)

        for ((x, y) in listOf(3 to 2, 5 to 3, 7 to 4)) assertTrue(grid[x, y], "on the edge at $x $y")
        assertFalse(grid[4, 2])
        assertTrue(grid[4, 3])
        assertFalse(grid[8, 4])
        assertTrue(grid[8, 5])
    }

    @Test
    fun `collinear cells fill only the segment between them`() {
        val row = BinaryGrid(14, 6)
        row[2, 3] = true
        row[9, 3] = true

        Hull.fill(row)

        assertEquals(8, row.filledCount())
        for (x in 2..9) assertTrue(row[x, 3], "cell $x")

        val diagonal = BinaryGrid(14, 14)
        diagonal[2, 2] = true
        diagonal[7, 7] = true

        Hull.fill(diagonal)

        assertEquals(6, diagonal.filledCount())
        for (i in 2..7) assertTrue(diagonal[i, i], "cell $i")
    }

    @Test
    fun `a single column fills only the span between its ends`() {
        val grid = BinaryGrid(10, 16)
        grid[4, 3] = true
        grid[4, 7] = true
        grid[4, 12] = true

        Hull.fill(grid)

        assertEquals(10, grid.filledCount())
        for (y in 3..12) assertTrue(grid[4, y], "cell $y")
        assertContentEquals(intArrayOf(4, 3, 4, 12), Hull.vertices(grid))
    }

    @Test
    fun `three or more collinear cells have only their two ends as vertices`() {
        val row = BinaryGrid(14, 6)
        for (x in listOf(2, 5, 6, 9)) row[x, 3] = true

        assertContentEquals(intArrayOf(2, 3, 9, 3), Hull.vertices(row))
        Hull.fill(row)
        assertEquals(8, row.filledCount())

        val diagonal = BinaryGrid(14, 14)
        for (i in listOf(2, 4, 5, 10)) diagonal[i, i] = true

        assertContentEquals(intArrayOf(2, 2, 10, 10), Hull.vertices(diagonal))
        Hull.fill(diagonal)
        assertEquals(9, diagonal.filledCount())
        for (i in 2..10) assertTrue(diagonal[i, i], "cell $i")
    }

    @Test
    fun `vertices leave out cells that lie on an edge`() {
        val grid = BinaryGrid(14, 10)
        grid[2, 2] = true
        grid[8, 2] = true
        grid[5, 2] = true
        grid[8, 8] = true

        assertContentEquals(intArrayOf(2, 2, 8, 2, 8, 8), Hull.vertices(grid))
    }

    @Test
    fun `fewer than two filled cells have no vertices`() {
        assertEquals(0, Hull.vertices(BinaryGrid(8, 8)).size)

        val single = BinaryGrid(8, 8)
        single[4, 4] = true
        assertEquals(0, Hull.vertices(single).size)
    }

    @Test
    fun `interior cells do not change the hull`() {
        val grid = BinaryGrid(12, 12)
        grid[2, 2] = true
        grid[9, 2] = true
        grid[2, 9] = true
        grid[9, 9] = true
        grid[5, 5] = true
        grid[6, 4] = true

        Hull.fill(grid)

        assertEquals(64, grid.filledCount())
        for (y in 2..9) {
            for (x in 2..9) assertTrue(grid[x, y], "cell $x $y")
        }
    }

    @Test
    fun `an empty grid and a single cell are left as they are`() {
        val empty = BinaryGrid(8, 8)
        Hull.fill(empty)
        assertEquals(0, empty.filledCount())

        val single = BinaryGrid(8, 8)
        single[4, 4] = true
        Hull.fill(single)
        assertEquals(1, single.filledCount())
        assertTrue(single[4, 4])
    }
}
