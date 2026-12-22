package app.logdate.client.stickerkit.contour

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComponentsTest {
    @Test
    fun `cells touching at a corner are one piece`() {
        val grid = BinaryGrid(4, 4)
        grid[1, 1] = true
        grid[2, 2] = true

        assertEquals(1, Components.label(grid).count)
    }

    @Test
    fun `separate pieces are labelled with their areas`() {
        val grid = BinaryGrid(6, 6)
        fill(grid, 0..1, 0..1)
        grid[4, 4] = true

        val labels = Components.label(grid)

        assertEquals(2, labels.count)
        assertEquals(listOf(4, 1), labels.areas.drop(1))
        assertEquals(1, labels.largest())
    }

    @Test
    fun `specks under one percent of the largest piece are removed`() {
        val grid = BinaryGrid(24, 24)
        fill(grid, 1..11, 1..11)
        grid[18, 18] = true
        fill(grid, 18..19, 2..2)

        Components.removeSpecks(grid)

        assertFalse(grid[18, 18])
        assertTrue(grid[18, 2])
        assertTrue(grid[19, 2])
        assertEquals(121 + 2, grid.filledCount())
    }

    @Test
    fun `bridging leaves one piece and every original cell`() {
        val grid = BinaryGrid(32, 14)
        fill(grid, 2..6, 2..8)
        fill(grid, 20..26, 3..7)
        grid[14, 11] = true
        val before = grid.cells.copyOf()

        Components.bridge(grid, radius = 1)

        assertEquals(1, Components.label(grid).count)
        assertKeepsEveryCell(before, grid)
    }

    @Test
    fun `the bridge runs between the nearest cells`() {
        val grid = BinaryGrid(20, 7)
        fill(grid, 2..4, 3..3)
        fill(grid, 12..14, 3..3)

        Components.bridge(grid, radius = 1)

        for (x in 5..11) assertTrue(grid[x, 3], "bridge cell $x")
        assertFalse(grid[8, 1])
        assertFalse(grid[8, 5])
    }

    @Test
    fun `forty separated pieces end as one piece with every original cell`() {
        val grid = BinaryGrid(288, 288)
        for (row in 0 until 5) {
            for (column in 0 until 8) {
                val x = 20 + column * 30
                val y = 20 + row * 30
                fill(grid, x..x + 2, y..y + 2)
            }
        }
        val before = grid.cells.copyOf()
        assertEquals(40, Components.label(grid).count)

        Components.bridge(grid, radius = 5)

        assertEquals(1, Components.label(grid).count)
        assertKeepsEveryCell(before, grid)
        assertFalse(grid[0, 0])
        assertFalse(grid[287, 287])
        assertReachesAtMost(before, grid, cells = 5 + 1)
    }

    @Test
    fun `a tight cluster and one far cell end as one piece with every original cell`() {
        val grid = BinaryGrid(256, 128)
        for (index in 0 until 33) grid[10 + index % 6 * 3, 24 + index / 6 * 3] = true
        grid[250, 97] = true
        val before = grid.cells.copyOf()
        assertEquals(34, Components.label(grid).count)

        Components.bridge(grid, radius = 1)

        assertEquals(1, Components.label(grid).count)
        assertKeepsEveryCell(before, grid)
    }

    @Test
    fun `thin hulls from many single cells always end as one piece`() {
        for (spacing in 3..4) {
            for (columns in 5..12) {
                for (top in 20..100 step 8) {
                    val grid = BinaryGrid(256, 128)
                    for (index in 0 until 33) grid[10 + index % columns * spacing, top + index / columns * spacing] = true
                    grid[250, 97] = true
                    val before = grid.cells.copyOf()

                    Components.bridge(grid, radius = 1)

                    assertEquals(1, Components.label(grid).count, "spacing $spacing, $columns columns, top $top")
                    assertKeepsEveryCell(before, grid)
                }
            }
        }
    }

    @Test
    fun `bridge radii below one are rejected`() {
        for (radius in listOf(0, -1)) {
            val grid = BinaryGrid(12, 12)
            grid[3, 3] = true
            grid[8, 8] = true

            val error = assertFailsWith<IllegalArgumentException> { Components.bridge(grid, radius) }

            assertTrue(error.message.orEmpty().contains("$radius"), "message names the radius $radius")
        }
    }

    /** The filled cells extend at most [cells] past the bounding box of the [before] cells on every side. */
    private fun assertReachesAtMost(
        before: BooleanArray,
        grid: BinaryGrid,
        cells: Int,
    ) {
        val original = extent(before, grid.width)
        val result = extent(grid.cells, grid.width)
        assertTrue(result[0] >= original[0] - cells, "left reach ${original[0] - result[0]} cells")
        assertTrue(result[1] >= original[1] - cells, "top reach ${original[1] - result[1]} cells")
        assertTrue(result[2] <= original[2] + cells, "right reach ${result[2] - original[2]} cells")
        assertTrue(result[3] <= original[3] + cells, "bottom reach ${result[3] - original[3]} cells")
    }

    /** Left, top, right and bottom of the filled cells, all inclusive. */
    private fun extent(
        cells: BooleanArray,
        width: Int,
    ): IntArray {
        val box = intArrayOf(Int.MAX_VALUE, Int.MAX_VALUE, Int.MIN_VALUE, Int.MIN_VALUE)
        for (i in cells.indices) {
            if (!cells[i]) continue
            box[0] = minOf(box[0], i % width)
            box[1] = minOf(box[1], i / width)
            box[2] = maxOf(box[2], i % width)
            box[3] = maxOf(box[3], i / width)
        }
        return box
    }

    private fun assertKeepsEveryCell(
        before: BooleanArray,
        grid: BinaryGrid,
    ) {
        for (i in before.indices) {
            if (before[i]) assertTrue(grid.cells[i], "cell $i was cleared")
        }
    }

    private fun fill(
        grid: BinaryGrid,
        xs: IntRange,
        ys: IntRange,
    ) {
        for (y in ys) {
            for (x in xs) grid[x, y] = true
        }
    }
}
