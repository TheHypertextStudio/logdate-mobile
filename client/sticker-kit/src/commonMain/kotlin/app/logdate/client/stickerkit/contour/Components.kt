package app.logdate.client.stickerkit.contour

/**
 * Connected pieces of the filled region. Pieces are 8-connected, so cells that touch only at a
 * corner belong together; [Holes] floods 4-connected empty space to match, and
 * [MarchingSquares] joins diagonal neighbours at saddles.
 */
internal object Components {
    /** A piece is noise when its area times this is below the largest piece's area (under 1%). */
    private const val SPECK_DIVISOR = 100

    /**
     * Upper bound on bridges per outline, so a mask full of separate pieces still finishes quickly.
     * Pieces still apart after that many bridges are joined through their convex [Hull].
     */
    private const val MAX_BRIDGES = 32

    /** Radius of the capsules along the hull edges: the narrowest that joins every lattice point of the hull. */
    private const val HULL_EDGE_RADIUS = 1

    class Labels(
        val ids: IntArray,
        val areas: IntArray,
    ) {
        val count: Int get() = areas.size - 1

        fun largest(): Int {
            var best = 1
            for (id in 2..count) {
                if (areas[id] > areas[best]) best = id
            }
            return best
        }
    }

    fun label(grid: BinaryGrid): Labels {
        val width = grid.width
        val height = grid.height
        val ids = IntArray(width * height)
        val areas = mutableListOf(0)
        val queue = IntArray(width * height)
        for (start in ids.indices) {
            if (!grid.cells[start] || ids[start] != 0) continue
            val id = areas.size
            ids[start] = id
            queue[0] = start
            var head = 0
            var tail = 1
            while (head < tail) {
                val cell = queue[head++]
                val x = cell % width
                val y = cell / width
                for (ny in maxOf(0, y - 1)..minOf(height - 1, y + 1)) {
                    for (nx in maxOf(0, x - 1)..minOf(width - 1, x + 1)) {
                        val neighbour = ny * width + nx
                        if (!grid.cells[neighbour] || ids[neighbour] != 0) continue
                        ids[neighbour] = id
                        queue[tail++] = neighbour
                    }
                }
            }
            areas.add(tail)
        }
        return Labels(ids, areas.toIntArray())
    }

    /** Clears pieces smaller than 1% of the largest piece, so stray mask noise does not sprout bridges. */
    fun removeSpecks(grid: BinaryGrid) {
        val labels = label(grid)
        if (labels.count <= 1) return
        val largestArea = labels.areas[labels.largest()]
        for (i in grid.cells.indices) {
            val id = labels.ids[i]
            if (id != 0 && labels.areas[id] * SPECK_DIVISOR < largestArea) grid.cells[i] = false
        }
    }

    /**
     * Joins every piece to the largest with a straight bridge of [radius] cells, closest piece
     * first, until one piece remains. A sticker of two cats gets one border around both.
     *
     * Bridging stops after [MAX_BRIDGES] bridges, so a sheet of stickers or a line of text with
     * dozens of pieces still finishes quickly. If more than one piece is left then, the convex
     * [Hull] of every filled cell is filled in and a capsule of one cell is drawn along each hull
     * edge. The hull of a thin cone holds lattice points that touch neither each other nor the
     * edges, and the capsules link them: exactly one piece always remains, and every original
     * cell is inside it. One cell is the least that links them, so no filled cell ends up more
     * than [radius] + 1 cells outside the bounding box of the original cells.
     *
     * @throws IllegalArgumentException if [radius] is below 1, because a narrower bridge cannot
     * cover a diagonal link.
     */
    fun bridge(
        grid: BinaryGrid,
        radius: Int,
    ) {
        require(radius >= 1) { "A bridge needs a radius of at least 1 cell, but was $radius" }
        repeat(MAX_BRIDGES) {
            val labels = label(grid)
            if (labels.count <= 1) return
            Capsule.fill(grid, nearestLink(grid, labels, labels.largest()), radius)
        }
        if (label(grid).count > 1) joinWithHull(grid)
    }

    private fun joinWithHull(grid: BinaryGrid) {
        val hull = Hull.vertices(grid)
        Hull.fill(grid, hull)
        val count = hull.size / 2
        for (i in 0 until count) {
            val next = (i + 1) % count
            Capsule.fill(grid, Link(hull[2 * i], hull[2 * i + 1], hull[2 * next], hull[2 * next + 1]), HULL_EDGE_RADIUS)
        }
    }

    private fun nearestLink(
        grid: BinaryGrid,
        labels: Labels,
        main: Int,
    ): Link {
        val width = grid.width
        val mainEdge = edgeCells(grid, labels) { it == main }
        val otherEdge = edgeCells(grid, labels) { it != main }
        var best = Long.MAX_VALUE
        var from = mainEdge[0]
        var to = otherEdge[0]
        for (a in mainEdge) {
            val ax = a % width
            val ay = a / width
            for (b in otherEdge) {
                val dx = (b % width - ax).toLong()
                val dy = (b / width - ay).toLong()
                val distance = dx * dx + dy * dy
                if (distance < best) {
                    best = distance
                    from = a
                    to = b
                }
            }
        }
        return Link(from % width, from / width, to % width, to / width)
    }

    /** Filled cells with an empty 4-neighbour, in index order, whose piece id matches [belongs]. */
    private fun edgeCells(
        grid: BinaryGrid,
        labels: Labels,
        belongs: (Int) -> Boolean,
    ): IntArray {
        val width = grid.width
        val edge = mutableListOf<Int>()
        for (i in grid.cells.indices) {
            val id = labels.ids[i]
            if (id == 0 || !belongs(id)) continue
            val x = i % width
            val y = i / width
            val touchesEmpty =
                x == 0 ||
                    !grid.cells[i - 1] ||
                    x == width - 1 ||
                    !grid.cells[i + 1] ||
                    y == 0 ||
                    !grid.cells[i - width] ||
                    y == grid.height - 1 ||
                    !grid.cells[i + width]
            if (touchesEmpty) edge.add(i)
        }
        return edge.toIntArray()
    }
}

/** A straight connection between two cells. */
internal class Link(
    val fromX: Int,
    val fromY: Int,
    val toX: Int,
    val toY: Int,
)
