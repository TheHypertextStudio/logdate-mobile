package app.logdate.client.stickerkit.contour

/**
 * Traces the outer boundary of the filled region. Vertices sit on the midpoints between
 * neighbouring cells and are returned in doubled coordinates (x * 2, y * 2), so every vertex is
 * an integer. Each cell segment keeps the filled side on its right, so loops run clockwise on
 * screen. Saddles join diagonal neighbours, matching the 8-connected pieces of [Components].
 * The grid's outermost ring must be empty. When several loops exist the longest is returned,
 * and loops are discovered in index order, so the result never depends on hash ordering.
 */
internal object MarchingSquares {
    private const val NONE = -1

    fun trace(grid: BinaryGrid): IntArray {
        if (grid.width < 2 || grid.height < 2) return IntArray(0)
        val stride = 2 * grid.width + 1
        val next = IntArray(stride * (2 * grid.height + 1)) { NONE }
        for (cy in 0 until grid.height - 1) {
            for (cx in 0 until grid.width - 1) {
                link(next, stride, cx, cy, cornerIndex(grid, cx, cy))
            }
        }
        return longestLoop(next, stride)
    }

    private fun cornerIndex(
        grid: BinaryGrid,
        cx: Int,
        cy: Int,
    ): Int {
        var index = 0
        if (grid[cx, cy]) index = index or 8
        if (grid[cx + 1, cy]) index = index or 4
        if (grid[cx + 1, cy + 1]) index = index or 2
        if (grid[cx, cy + 1]) index = index or 1
        return index
    }

    private fun link(
        next: IntArray,
        stride: Int,
        cx: Int,
        cy: Int,
        index: Int,
    ) {
        val top = (2 * cy) * stride + 2 * cx + 1
        val right = (2 * cy + 1) * stride + 2 * cx + 2
        val bottom = (2 * cy + 2) * stride + 2 * cx + 1
        val left = (2 * cy + 1) * stride + 2 * cx
        when (index) {
            1 -> {
                next[left] = bottom
            }

            2 -> {
                next[bottom] = right
            }

            3 -> {
                next[left] = right
            }

            4 -> {
                next[right] = top
            }

            5 -> {
                next[left] = top
                next[right] = bottom
            }

            6 -> {
                next[bottom] = top
            }

            7 -> {
                next[left] = top
            }

            8 -> {
                next[top] = left
            }

            9 -> {
                next[top] = bottom
            }

            10 -> {
                next[top] = right
                next[bottom] = left
            }

            11 -> {
                next[top] = right
            }

            12 -> {
                next[right] = left
            }

            13 -> {
                next[right] = bottom
            }

            14 -> {
                next[bottom] = left
            }
        }
    }

    private fun longestLoop(
        next: IntArray,
        stride: Int,
    ): IntArray {
        val visited = BooleanArray(next.size)
        var best = IntArray(0)
        for (start in next.indices) {
            if (next[start] == NONE || visited[start]) continue
            val loop = walk(next, visited, start, stride)
            if (loop.size > best.size) best = loop
        }
        return best
    }

    private fun walk(
        next: IntArray,
        visited: BooleanArray,
        start: Int,
        stride: Int,
    ): IntArray {
        val points = mutableListOf<Int>()
        var key = start
        while (key != NONE && !visited[key]) {
            visited[key] = true
            points.add(key % stride)
            points.add(key / stride)
            key = next[key]
        }
        return points.toIntArray()
    }
}
