package app.logdate.client.stickerkit.contour

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EdgeSplitTest {
    @Test
    fun `edges of two cells or less are only scaled`() {
        val square = intArrayOf(0, 0, 4, 0, 4, 4, 0, 4)

        assertContentEquals(intArrayOf(0, 0, 32, 0, 32, 32, 0, 32), EdgeSplit.nearEnds(square, limitCells = 1))
    }

    @Test
    fun `a long edge gets a point one cell from each end`() {
        val square = intArrayOf(0, 0, 20, 0, 20, 20, 0, 20)

        assertContentEquals(
            intArrayOf(0, 0, 16, 0, 144, 0, 160, 0, 160, 16, 160, 144, 160, 160, 144, 160, 16, 160, 0, 160, 0, 144, 0, 16),
            EdgeSplit.nearEnds(square, limitCells = 1),
        )
    }

    @Test
    fun `corners that cut less than a cell deep are not split`() {
        val rectangle = intArrayOf(0, 0, 5, 0, 5, 2, 0, 2)

        assertContentEquals(intArrayOf(0, 0, 40, 0, 40, 16, 0, 16), EdgeSplit.nearEnds(rectangle, limitCells = 1))
    }

    @Test
    fun `only the sharp end of an edge is split`() {
        val bent = intArrayOf(0, 0, 100, -2, 200, 0, 200, 200, 0, 200)

        assertContentEquals(
            intArrayOf(
                0,
                0,
                16,
                0,
                800,
                -16,
                1584,
                0,
                1600,
                0,
                1600,
                16,
                1600,
                1584,
                1600,
                1600,
                1584,
                1600,
                16,
                1600,
                0,
                1600,
                0,
                1584,
                0,
                16,
            ),
            EdgeSplit.nearEnds(bent, limitCells = 1),
        )
    }

    @Test
    fun `a concave corner is never split`() {
        val ell = intArrayOf(0, 0, 40, 0, 40, 20, 20, 20, 20, 40, 0, 40)

        assertContentEquals(
            intArrayOf(
                0,
                0,
                16,
                0,
                304,
                0,
                320,
                0,
                320,
                16,
                320,
                144,
                320,
                160,
                304,
                160,
                160,
                160,
                160,
                304,
                160,
                320,
                144,
                320,
                16,
                320,
                0,
                320,
                0,
                304,
                0,
                16,
            ),
            EdgeSplit.nearEnds(ell, limitCells = 1),
        )
    }

    @Test
    fun `a traced shape winds clockwise so its inside corner is the one never split`() {
        val grid = BinaryGrid(40, 40)
        for (y in 0 until grid.height) {
            for (x in 0 until grid.width) {
                if ((x in 5..34 && y in 5..14) || (x in 5..14 && y in 5..34)) grid[x, y] = true
            }
        }
        val loop = Simplify.closedLoop(MarchingSquares.trace(grid))
        val split = EdgeSplit.nearEnds(loop, limitCells = 1)
        val inside = (0 until loop.size / 2).filter { cross(loop, it) > 0L }

        assertTrue(signedArea(loop) > 0L, "clockwise on screen has a positive shoelace sum")
        assertTrue(inside.isNotEmpty(), "an L has an inside corner")
        for (vertex in inside) {
            val x = loop[2 * vertex] * EdgeSplit.SCALE
            val y = loop[2 * vertex + 1] * EdgeSplit.SCALE
            for (i in 0 until split.size / 2) {
                val dx = split[2 * i] - x
                val dy = split[2 * i + 1] - y
                val isInsideCorner =
                    inside.any {
                        loop[2 * it] * EdgeSplit.SCALE == split[2 * i] &&
                            loop[2 * it + 1] * EdgeSplit.SCALE == split[2 * i + 1]
                    }
                if (isInsideCorner) continue
                assertTrue(dx * dx + dy * dy > NEAR_SQUARED, "no point is added within a cell and a half of the inside corner at $x $y")
            }
        }
    }

    @Test
    fun `an edge of four by one units is never split`() {
        val loop = intArrayOf(0, 0, 4, 1, 8, 0, 8, 8, 0, 8)

        assertContentEquals(intArrayOf(0, 0, 32, 8, 64, 0, 64, 64, 0, 64), EdgeSplit.nearEnds(loop, limitCells = 1))
    }

    @Test
    fun `a simplified disk gets no extra points`() {
        val grid = BinaryGrid(240, 240)
        for (y in 0 until grid.height) {
            for (x in 0 until grid.width) {
                if ((x - 120) * (x - 120) + (y - 120) * (y - 120) <= 100 * 100) grid[x, y] = true
            }
        }
        val loop = Simplify.closedLoop(MarchingSquares.trace(grid))

        assertEquals(loop.size, EdgeSplit.nearEnds(loop, limitCells = 1).size)
    }

    @Test
    fun `a diagonal edge is split one cell from each end along the edge`() {
        val triangle = intArrayOf(0, 0, 30, 40, 0, 40)

        assertContentEquals(
            intArrayOf(0, 0, 9, 12, 231, 308, 240, 320, 224, 320, 16, 320, 0, 320, 0, 304, 0, 16),
            EdgeSplit.nearEnds(triangle, limitCells = 1),
        )
    }

    @Test
    fun `the floor square root is exact`() {
        for ((value, root) in listOf(
            0L to 0L,
            1L to 1L,
            2L to 1L,
            3L to 1L,
            4L to 2L,
            15L to 3L,
            16L to 4L,
            17L to 4L,
            1_000_000L to 1_000L,
        )) {
            assertEquals(root, EdgeSplit.floorSqrt(value), "floor square root of $value")
        }
        assertEquals(3_037_000_499L, EdgeSplit.floorSqrt(Long.MAX_VALUE))
        assertEquals(3_037_000_499L, EdgeSplit.floorSqrt(3_037_000_499L * 3_037_000_499L))
        assertEquals(3_037_000_498L, EdgeSplit.floorSqrt(3_037_000_499L * 3_037_000_499L - 1))
    }

    private fun cross(
        loop: IntArray,
        vertex: Int,
    ): Long {
        val count = loop.size / 2
        val previous = (vertex + count - 1) % count
        val next = (vertex + 1) % count
        val ux = (loop[2 * previous] - loop[2 * vertex]).toLong()
        val uy = (loop[2 * previous + 1] - loop[2 * vertex + 1]).toLong()
        val vx = (loop[2 * next] - loop[2 * vertex]).toLong()
        val vy = (loop[2 * next + 1] - loop[2 * vertex + 1]).toLong()
        return ux * vy - uy * vx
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

    private companion object {
        /** A cell and a half in scaled units, squared: one cell is 16 units. */
        const val NEAR_SQUARED = 24 * 24
    }
}
