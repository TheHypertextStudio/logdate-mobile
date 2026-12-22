package app.logdate.client.stickerkit.contour

import kotlin.test.Test
import kotlin.test.assertContentEquals

class SimplifyTest {
    @Test
    fun `collinear points collapse to the corners`() {
        val square = intArrayOf(0, 0, 5, 0, 10, 0, 10, 5, 10, 10, 5, 10, 0, 10, 0, 5)

        assertContentEquals(intArrayOf(0, 0, 10, 0, 10, 10, 0, 10), Simplify.closedLoop(square))
    }

    @Test
    fun `a point two units off its chord is kept`() {
        val loop = intArrayOf(0, 0, 4, 2, 8, 0, 8, 8, 0, 8)

        assertContentEquals(loop, Simplify.closedLoop(loop))
    }

    @Test
    fun `a point one unit off its chord is dropped`() {
        val loop = intArrayOf(0, 0, 4, 1, 8, 0, 8, 8, 0, 8)

        assertContentEquals(intArrayOf(0, 0, 8, 0, 8, 8, 0, 8), Simplify.closedLoop(loop))
    }

    @Test
    fun `three points are returned unchanged`() {
        val triangle = intArrayOf(0, 0, 4, 0, 0, 4)

        assertContentEquals(triangle, Simplify.closedLoop(triangle))
    }
}
