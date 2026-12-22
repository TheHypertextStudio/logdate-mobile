package app.logdate.client.stickerkit.contour

/**
 * The convex hull of the filled cells, computed with Andrew's monotone chain over cell
 * coordinates and `Long` cross products, so every platform fills the same cells.
 */
internal object Hull {
    /** Fills every cell whose centre lies inside or on the convex hull of the filled cells. */
    fun fill(grid: BinaryGrid) = fill(grid, vertices(grid))

    /** Fills every cell whose centre lies inside or on the polygon with the given [hull] vertices, as [vertices] returns them. */
    fun fill(
        grid: BinaryGrid,
        hull: IntArray,
    ) {
        val count = hull.size / 2
        if (count < 2) return
        var minX = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        for (i in 0 until count) {
            minX = minOf(minX, hull[2 * i])
            maxX = maxOf(maxX, hull[2 * i])
            minY = minOf(minY, hull[2 * i + 1])
            maxY = maxOf(maxY, hull[2 * i + 1])
        }
        for (y in minY..maxY) {
            for (x in minX..maxX) {
                if (insideOrOn(hull, x, y)) grid[x, y] = true
            }
        }
    }

    /**
     * Hull vertices as `x0, y0, x1, y1, ...`, turning the same way throughout and without
     * collinear points; the edge from the last vertex back to the first closes the polygon.
     * Empty when fewer than two cells are filled. For a hull of two cells (a row, a column or any
     * other line of cells) the edges run there and back, and the bounding box that [fill] scans
     * limits the line to the segment between them.
     */
    fun vertices(grid: BinaryGrid): IntArray {
        val points = columnExtremes(grid)
        val count = points.size / 2
        if (count < 2) return IntArray(0)
        val hull = IntArray(4 * count)
        var size = 0

        fun push(
            index: Int,
            floor: Int,
        ) {
            val x = points[2 * index]
            val y = points[2 * index + 1]
            while (size >= floor && cross(hull, size - 2, size - 1, x, y) <= 0L) size--
            hull[2 * size] = x
            hull[2 * size + 1] = y
            size++
        }

        for (i in 0 until count) push(i, floor = 2)
        val lowerSize = size + 1
        for (i in count - 2 downTo 0) push(i, floor = lowerSize)
        return hull.copyOf(2 * (size - 1))
    }

    /**
     * The topmost and bottommost filled cell of every column, ordered by x then y. Every hull
     * vertex is one of them, and the order is what the monotone chain needs without a sort.
     */
    private fun columnExtremes(grid: BinaryGrid): IntArray {
        val points = IntArray(4 * grid.width)
        var size = 0
        for (x in 0 until grid.width) {
            var top = -1
            var bottom = -1
            for (y in 0 until grid.height) {
                if (!grid[x, y]) continue
                if (top < 0) top = y
                bottom = y
            }
            if (top < 0) continue
            points[size++] = x
            points[size++] = top
            if (bottom == top) continue
            points[size++] = x
            points[size++] = bottom
        }
        return points.copyOf(size)
    }

    private fun insideOrOn(
        hull: IntArray,
        x: Int,
        y: Int,
    ): Boolean {
        val count = hull.size / 2
        for (i in 0 until count) {
            if (cross(hull, i, (i + 1) % count, x, y) < 0L) return false
        }
        return true
    }

    /** Positive when the cell ([x], [y]) lies to the left of the edge from vertex [from] to vertex [to]. */
    private fun cross(
        hull: IntArray,
        from: Int,
        to: Int,
        x: Int,
        y: Int,
    ): Long {
        val ax = hull[2 * from]
        val ay = hull[2 * from + 1]
        return (hull[2 * to] - ax).toLong() * (y - ay) - (hull[2 * to + 1] - ay).toLong() * (x - ax)
    }
}
