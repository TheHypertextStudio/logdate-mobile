package app.logdate.client.stickerkit.contour

/**
 * Keeps [Chaikin] from pulling convex corners far inside the traced outline, without taking its
 * smoothing away from curves. Corner cutting joins the points a quarter of the way along the two
 * edges at a vertex, so after simplification a square is four vertices and each cut grows with
 * the artwork. For a vertex Q with neighbours P and R, let u = P - Q and v = R - Q: the first cut
 * then passes |u x v| / (4 |v - u|) from Q. Where that is more than the limit, the edge gets a
 * point one cell from Q, which leaves one-cell edges at the corner so the cut stays within a
 * fraction of a cell. Shallower cuts, such as those along a simplified circle or at the round
 * tip of a dilated point, are left alone, because splitting them would trade Chaikin's rounding
 * for straight runs.
 *
 * Only convex vertices are split. [MarchingSquares] loops run clockwise on screen, where
 * cross(u, v) is negative at a convex vertex. A cut at a concave vertex moves the outline away
 * from the artwork instead of into it, so splitting one would only add a hard inside corner.
 *
 * Input coordinates are doubled cell positions from [MarchingSquares], so one cell is two units.
 * Output coordinates are multiplied by [SCALE], which lets the new points sit within a fraction
 * of a cell of the edge in integer arithmetic.
 */
internal object EdgeSplit {
    const val SCALE: Int = 8

    /** One cell in output units: a doubled coordinate spans half a cell, then [SCALE] applies. */
    private const val CELL: Int = 2 * SCALE

    /**
     * Edges shorter than 33 units (one past two cells) are never split, because the two points one
     * cell from the ends would meet. A vertex with a deep cut always has edges longer than four
     * cells, so this only guards the arithmetic.
     */
    private const val MIN_SPLIT_SQUARED: Long = (2L * CELL + 1) * (2L * CELL + 1)

    /** The cut is deeper than n cells when (u x v)^2 exceeds 16 * (n * CELL)^2 * |v - u|^2. */
    private const val CUT_LIMIT: Long = 16L * CELL * CELL
    private const val HIGHEST_EVEN_BIT = 62

    /** Splits the loop beside convex vertices whose first smoothing cut is deeper than [limitCells] cells. */
    fun nearEnds(
        points: IntArray,
        limitCells: Int,
    ): IntArray {
        val count = points.size / 2
        val scaled = IntArray(points.size) { points[it] * SCALE }
        val sharp = BooleanArray(count) { cutsDeeperThanLimit(scaled, count, it, limitCells.toLong()) }
        val out = IntArray(points.size + extraValues(scaled, sharp))
        var next = 0
        for (i in 0 until count) {
            val j = (i + 1) % count
            val startX = scaled[2 * i]
            val startY = scaled[2 * i + 1]
            out[next++] = startX
            out[next++] = startY
            val lengthSquared = edgeLengthSquared(scaled, i, j)
            if (lengthSquared < MIN_SPLIT_SQUARED) continue
            val length = floorSqrt(lengthSquared)
            val stepX = ((scaled[2 * j] - startX).toLong() * CELL / length).toInt()
            val stepY = ((scaled[2 * j + 1] - startY).toLong() * CELL / length).toInt()
            if (sharp[i]) {
                out[next++] = startX + stepX
                out[next++] = startY + stepY
            }
            if (sharp[j]) {
                out[next++] = scaled[2 * j] - stepX
                out[next++] = scaled[2 * j + 1] - stepY
            }
        }
        return out
    }

    /** Largest integer whose square is at most [value], which must not be negative. */
    fun floorSqrt(value: Long): Long {
        var remainder = value
        var root = 0L
        var bit = 1L shl HIGHEST_EVEN_BIT
        while (bit > remainder) bit = bit shr 2
        while (bit != 0L) {
            if (remainder >= root + bit) {
                remainder -= root + bit
                root = (root shr 1) + bit
            } else {
                root = root shr 1
            }
            bit = bit shr 2
        }
        return root
    }

    private fun cutsDeeperThanLimit(
        scaled: IntArray,
        count: Int,
        vertex: Int,
        limitCells: Long,
    ): Boolean {
        val previous = (vertex + count - 1) % count
        val next = (vertex + 1) % count
        val ux = (scaled[2 * previous] - scaled[2 * vertex]).toLong()
        val uy = (scaled[2 * previous + 1] - scaled[2 * vertex + 1]).toLong()
        val vx = (scaled[2 * next] - scaled[2 * vertex]).toLong()
        val vy = (scaled[2 * next + 1] - scaled[2 * vertex + 1]).toLong()
        val cross = ux * vy - uy * vx
        if (cross >= 0L) return false
        val chordX = vx - ux
        val chordY = vy - uy
        return cross * cross > CUT_LIMIT * limitCells * limitCells * (chordX * chordX + chordY * chordY)
    }

    /** Each point inserted beside a sharp end of a splittable edge adds two values. */
    private fun extraValues(
        scaled: IntArray,
        sharp: BooleanArray,
    ): Int {
        var extra = 0
        for (i in sharp.indices) {
            val j = (i + 1) % sharp.size
            if (edgeLengthSquared(scaled, i, j) < MIN_SPLIT_SQUARED) continue
            if (sharp[i]) extra += 2
            if (sharp[j]) extra += 2
        }
        return extra
    }

    private fun edgeLengthSquared(
        scaled: IntArray,
        from: Int,
        to: Int,
    ): Long {
        val dx = (scaled[2 * to] - scaled[2 * from]).toLong()
        val dy = (scaled[2 * to + 1] - scaled[2 * from + 1]).toLong()
        return dx * dx + dy * dy
    }
}
