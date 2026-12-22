package app.logdate.client.stickerkit

import kotlin.math.abs
import kotlin.math.sqrt

internal class PixelBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/** Measures an outline in artwork pixels, so tests read like the artwork they describe. */
internal object OutlineMeasure {
    private const val OPAQUE_ALPHA = 128
    private const val TAN_HALF_DEGREE = 0.00872687

    fun bounds(
        outline: StickerOutline,
        width: Int,
        height: Int,
    ): PixelBox {
        val points = outline.points
        var left = Float.MAX_VALUE
        var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (i in points.indices step 2) {
            val x = points[i] * width
            val y = points[i + 1] * height
            left = minOf(left, x)
            right = maxOf(right, x)
            top = minOf(top, y)
            bottom = maxOf(bottom, y)
        }
        return PixelBox(left, top, right, bottom)
    }

    /** Even-odd test of the artwork pixel position ([x], [y]) against the outline. */
    fun contains(
        outline: StickerOutline,
        width: Int,
        height: Int,
        x: Float,
        y: Float,
    ): Boolean {
        val points = outline.points
        val count = points.size / 2
        var inside = false
        var j = count - 1
        for (i in 0 until count) {
            val xi = points[2 * i] * width
            val yi = points[2 * i + 1] * height
            val xj = points[2 * j] * width
            val yj = points[2 * j + 1] * height
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /**
     * Counts the opaque pixel centres of [mask] that lie outside [outline] by more than [distance]
     * pixels. An outline that covers its artwork returns zero.
     */
    fun uncovered(
        outline: StickerOutline,
        mask: AlphaMask,
        distance: Float,
    ): Int {
        val limit = distance.toDouble() * distance
        var count = 0
        for (y in 0 until mask.height) {
            for (x in 0 until mask.width) {
                if (mask[x, y] < OPAQUE_ALPHA) continue
                val centreX = x + 0.5f
                val centreY = y + 0.5f
                if (contains(outline, mask.width, mask.height, centreX, centreY)) continue
                if (squaredDistanceToBoundary(outline, mask.width, mask.height, centreX, centreY) > limit) count++
            }
        }
        return count
    }

    private fun squaredDistanceToBoundary(
        outline: StickerOutline,
        width: Int,
        height: Int,
        x: Float,
        y: Float,
    ): Double {
        val points = outline.points
        val count = points.size / 2
        var best = Double.MAX_VALUE
        var j = count - 1
        for (i in 0 until count) {
            val ax = points[2 * j].toDouble() * width
            val ay = points[2 * j + 1].toDouble() * height
            val dx = points[2 * i].toDouble() * width - ax
            val dy = points[2 * i + 1].toDouble() * height - ay
            val lengthSquared = dx * dx + dy * dy
            val along = if (lengthSquared == 0.0) 0.0 else (((x - ax) * dx + (y - ay) * dy) / lengthSquared).coerceIn(0.0, 1.0)
            val offsetX = x - (ax + along * dx)
            val offsetY = y - (ay + along * dy)
            best = minOf(best, offsetX * offsetX + offsetY * offsetY)
            j = i
        }
        return best
    }

    /**
     * Length in artwork pixels of the longest stretch of outline whose vertices turn by less than
     * half a degree, so a smooth curve measures short and a polygon measures long.
     */
    fun longestStraightRun(
        outline: StickerOutline,
        width: Int,
        height: Int,
    ): Float {
        val points = outline.points
        val count = points.size / 2
        var longest = 0.0
        var run = 0.0
        for (i in 0 until count) {
            val before = (i + count - 1) % count
            val after = (i + 1) % count
            val inX = (points[2 * i] - points[2 * before]).toDouble() * width
            val inY = (points[2 * i + 1] - points[2 * before + 1]).toDouble() * height
            val outX = (points[2 * after] - points[2 * i]).toDouble() * width
            val outY = (points[2 * after + 1] - points[2 * i + 1]).toDouble() * height
            val cross = inX * outY - inY * outX
            val dot = inX * outX + inY * outY
            val straight = dot > 0.0 && abs(cross) < TAN_HALF_DEGREE * dot
            run = if (straight) run + sqrt(outX * outX + outY * outY) else sqrt(outX * outX + outY * outY)
            longest = maxOf(longest, run)
        }
        return longest.toFloat()
    }

    fun area(
        outline: StickerOutline,
        width: Int,
        height: Int,
    ): Float {
        val points = outline.points
        val count = points.size / 2
        var sum = 0f
        for (i in 0 until count) {
            val j = (i + 1) % count
            sum += points[2 * i] * width * points[2 * j + 1] * height - points[2 * j] * width * points[2 * i + 1] * height
        }
        return abs(sum) / 2f
    }
}
