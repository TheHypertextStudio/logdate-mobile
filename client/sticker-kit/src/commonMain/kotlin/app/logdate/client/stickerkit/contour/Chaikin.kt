package app.logdate.client.stickerkit.contour

/**
 * Chaikin corner cutting on a closed loop: each pass replaces every edge P to Q with the points
 * one quarter and three quarters of the way along it. Coordinates are multiplied by 4 per pass
 * instead of divided, so the arithmetic stays in integers; after [smooth] they are [SCALE]
 * times the input. Loops of fewer than three points are returned unchanged and unscaled.
 */
internal object Chaikin {
    const val ITERATIONS: Int = 2
    const val SCALE: Int = 16
    private const val MIN_VALUES = 6

    fun smooth(points: IntArray): IntArray {
        if (points.size < MIN_VALUES) return points.copyOf()
        var current = points
        repeat(ITERATIONS) { current = pass(current) }
        return current
    }

    fun pass(points: IntArray): IntArray {
        val count = points.size / 2
        val out = IntArray(count * 4)
        for (i in 0 until count) {
            val j = (i + 1) % count
            val px = points[2 * i]
            val py = points[2 * i + 1]
            val qx = points[2 * j]
            val qy = points[2 * j + 1]
            out[4 * i] = 3 * px + qx
            out[4 * i + 1] = 3 * py + qy
            out[4 * i + 2] = px + 3 * qx
            out[4 * i + 3] = py + 3 * qy
        }
        return out
    }
}
