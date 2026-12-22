package app.logdate.client.stickerkit.contour

/** Fills enclosed empty regions, so the silhouette has one outer edge and nothing inside it. */
internal object Holes {
    /** Fills every empty cell that cannot reach the grid border through 4-connected empty cells. */
    fun fill(grid: BinaryGrid) {
        val width = grid.width
        val height = grid.height
        if (width == 0 || height == 0) return
        val outside = BooleanArray(width * height)
        val queue = IntArray(width * height)
        var tail = 0

        fun reach(cell: Int) {
            if (grid.cells[cell] || outside[cell]) return
            outside[cell] = true
            queue[tail++] = cell
        }

        for (x in 0 until width) {
            reach(x)
            reach((height - 1) * width + x)
        }
        for (y in 0 until height) {
            reach(y * width)
            reach(y * width + width - 1)
        }
        var head = 0
        while (head < tail) {
            val cell = queue[head++]
            val x = cell % width
            if (x > 0) reach(cell - 1)
            if (x < width - 1) reach(cell + 1)
            if (cell >= width) reach(cell - width)
            if (cell < (height - 1) * width) reach(cell + width)
        }
        for (i in grid.cells.indices) {
            if (!outside[i]) grid.cells[i] = true
        }
    }
}
