package app.logdate.client.stickerkit.contour

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MorphologyTest {
    @Test
    fun `dilation fills every cell within the radius`() {
        val grid = BinaryGrid(9, 9)
        grid[4, 4] = true

        Morphology.dilate(grid, radiusMilli = 2_000)

        for (y in 0 until 9) {
            for (x in 0 until 9) {
                val squared = (x - 4) * (x - 4) + (y - 4) * (y - 4)
                assertEquals(squared <= 4, grid[x, y], "cell $x $y")
            }
        }
    }

    @Test
    fun `fractional radii compare exactly`() {
        val grid = BinaryGrid(9, 1)
        grid[4, 0] = true

        Morphology.dilate(grid, radiusMilli = 1_999)

        assertTrue(grid[3, 0])
        assertFalse(grid[2, 0])
    }

    @Test
    fun `erosion removes cells within the radius of an empty cell`() {
        val grid = BinaryGrid(7, 7)
        for (y in 1..5) {
            for (x in 1..5) grid[x, y] = true
        }

        Morphology.erode(grid, radius = 1)

        for (y in 0 until 7) {
            for (x in 0 until 7) {
                assertEquals(x in 2..4 && y in 2..4, grid[x, y], "cell $x $y")
            }
        }
    }

    @Test
    fun `dilating then eroding closes a narrow gap`() {
        val grid = BinaryGrid(16, 9)
        for (y in 3..5) {
            for (x in 3..6) grid[x, y] = true
            for (x in 9..12) grid[x, y] = true
        }

        Morphology.dilate(grid, radiusMilli = 2_000)
        Morphology.erode(grid, radius = 2)

        assertTrue(grid[7, 4])
        assertTrue(grid[8, 4])
        assertTrue(grid[3, 3])
        assertTrue(grid[12, 5])
    }
}
