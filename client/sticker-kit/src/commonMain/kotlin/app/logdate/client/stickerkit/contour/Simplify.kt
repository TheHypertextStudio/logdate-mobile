package app.logdate.client.stickerkit.contour

/**
 * Ramer-Douglas-Peucker simplification of a closed loop of integer points. A point is kept when
 * it lies more than 1.5 units (0.75 cells in doubled coordinates) from the chord that would
 * replace it; the comparison 4 * cross^2 > 9 * length^2 is exact in Long arithmetic. The loop
 * is split at its first point and the point farthest from it, and each half is simplified with
 * an explicit stack so long loops cannot overflow the call stack on Kotlin/Native.
 */
internal object Simplify {
    private const val TOLERANCE_SQUARED_NUMERATOR = 9L
    private const val TOLERANCE_SQUARED_DENOMINATOR = 4L

    fun closedLoop(points: IntArray): IntArray {
        val count = points.size / 2
        if (count <= 3) return points.copyOf()
        val far = farthestFromFirst(points, count)
        val keep = BooleanArray(count)
        keep[0] = true
        keep[far] = true
        mark(points, count, 0, far, keep)
        mark(points, count, far, count, keep)
        return collect(points, keep)
    }

    private fun farthestFromFirst(
        points: IntArray,
        count: Int,
    ): Int {
        var best = 1
        var bestDistance = -1L
        for (i in 1 until count) {
            val dx = (points[2 * i] - points[0]).toLong()
            val dy = (points[2 * i + 1] - points[1]).toLong()
            val distance = dx * dx + dy * dy
            if (distance > bestDistance) {
                bestDistance = distance
                best = i
            }
        }
        return best
    }

    /** Marks points to keep between [from] and [to]; index [to] == count means the first point again. */
    private fun mark(
        points: IntArray,
        count: Int,
        from: Int,
        to: Int,
        keep: BooleanArray,
    ) {
        val pending = ArrayDeque<Int>()
        pending.addLast(from)
        pending.addLast(to)
        while (pending.isNotEmpty()) {
            val end = pending.removeLast()
            val start = pending.removeLast()
            if (end - start < 2) continue
            val split = farthestBeyondTolerance(points, count, start, end) ?: continue
            keep[split] = true
            pending.addLast(start)
            pending.addLast(split)
            pending.addLast(split)
            pending.addLast(end)
        }
    }

    private fun farthestBeyondTolerance(
        points: IntArray,
        count: Int,
        start: Int,
        end: Int,
    ): Int? {
        val ax = points[2 * (start % count)].toLong()
        val ay = points[2 * (start % count) + 1].toLong()
        val dx = points[2 * (end % count)] - ax
        val dy = points[2 * (end % count) + 1] - ay
        val lengthSquared = dx * dx + dy * dy
        var best = -1
        var bestDeviation = -1L
        for (i in start + 1 until end) {
            val px = points[2 * i] - ax
            val py = points[2 * i + 1] - ay
            val cross = px * dy - py * dx
            val deviation = if (lengthSquared == 0L) px * px + py * py else cross * cross
            if (deviation > bestDeviation) {
                bestDeviation = deviation
                best = i
            }
        }
        val scale = if (lengthSquared == 0L) 1L else lengthSquared
        val beyond = TOLERANCE_SQUARED_DENOMINATOR * bestDeviation > TOLERANCE_SQUARED_NUMERATOR * scale
        return if (beyond) best else null
    }

    private fun collect(
        points: IntArray,
        keep: BooleanArray,
    ): IntArray {
        val out = IntArray(keep.count { it } * 2)
        var j = 0
        for (i in keep.indices) {
            if (!keep[i]) continue
            out[j++] = points[2 * i]
            out[j++] = points[2 * i + 1]
        }
        return out
    }
}
