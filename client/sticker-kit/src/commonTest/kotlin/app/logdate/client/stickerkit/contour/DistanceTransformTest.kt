package app.logdate.client.stickerkit.contour

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DistanceTransformTest {
    @Test
    fun `squared distances match brute force on scattered grids`() {
        var seed = 7L
        repeat(20) {
            val grid = BinaryGrid(17, 11)
            for (i in grid.cells.indices) {
                seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
                grid.cells[i] = seed % 9L == 0L
            }
            grid.cells[0] = true

            assertContentEquals(bruteForce(grid), DistanceTransform.squared(grid, feature = true))
        }
    }

    @Test
    fun `a single feature yields dx squared plus dy squared`() {
        val grid = BinaryGrid(7, 5)
        grid[3, 2] = true

        val distances = DistanceTransform.squared(grid, feature = true)

        for (y in 0 until 5) {
            for (x in 0 until 7) {
                assertEquals(((x - 3) * (x - 3) + (y - 2) * (y - 2)).toLong(), distances[y * 7 + x])
            }
        }
    }

    @Test
    fun `cells with no feature anywhere are at least FAR away`() {
        val distances = DistanceTransform.squared(BinaryGrid(4, 3), feature = true)

        assertTrue(distances.all { it >= DistanceTransform.FAR })
    }

    @Test
    fun `empty cells can be the features`() {
        val grid = BinaryGrid(5, 1)
        for (x in 1 until 5) grid[x, 0] = true

        assertContentEquals(longArrayOf(0, 1, 4, 9, 16), DistanceTransform.squared(grid, feature = false))
    }

    private fun bruteForce(grid: BinaryGrid): LongArray =
        LongArray(grid.width * grid.height) { i ->
            val x = i % grid.width
            val y = i / grid.width
            var best = Long.MAX_VALUE
            for (j in grid.cells.indices) {
                if (!grid.cells[j]) continue
                val dx = (j % grid.width - x).toLong()
                val dy = (j / grid.width - y).toLong()
                best = minOf(best, dx * dx + dy * dy)
            }
            best
        }
}
