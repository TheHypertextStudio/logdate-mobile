package app.logdate.feature.stickers.segmentation

import app.logdate.client.stickerkit.AlphaMask
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * The refine tools' edits on a sticker mask. Each returns a new mask and leaves its input unchanged.
 * Points are normalized to the mask (0..1 of its width and height), and pixels are tested at their centres.
 */
object MaskEdits {
    private const val OPAQUE: Byte = -1
    private const val CLEAR: Byte = 0

    /** Each pixel keeps the stronger alpha of [a] and [b]. */
    fun union(
        a: AlphaMask,
        b: AlphaMask,
    ): AlphaMask {
        require(a.width == b.width && a.height == b.height) {
            "Cannot merge a ${a.width}x${a.height} mask with a ${b.width}x${b.height} mask"
        }
        val alpha =
            ByteArray(a.alpha.size) { index ->
                max(a.alpha[index].toInt() and 0xFF, b.alpha[index].toInt() and 0xFF).toByte()
            }
        return AlphaMask(a.width, a.height, alpha)
    }

    /** Paints, or erases when [add] is false, a hard-edged disc whose radius is [radiusFraction] of the long edge. */
    fun brush(
        mask: AlphaMask,
        center: NormalizedPoint,
        radiusFraction: Float,
        add: Boolean,
    ): AlphaMask = brushStroke(mask, listOf(center), radiusFraction, add)

    /**
     * Applies the [brush] disc at every one of [centers] in order, into a single copy of [mask]. A drag costs
     * one copy however many points it has, and the result equals folding [brush] over [centers].
     */
    fun brushStroke(
        mask: AlphaMask,
        centers: List<NormalizedPoint>,
        radiusFraction: Float,
        add: Boolean,
    ): AlphaMask {
        val alpha = mask.alpha.copyOf()
        val radius = radiusFraction.toDouble() * max(mask.width, mask.height)
        if (radius <= 0.0) return AlphaMask(mask.width, mask.height, alpha)
        val value = if (add) OPAQUE else CLEAR
        for (center in centers) stampDisc(alpha, mask.width, mask.height, center, radius, value)
        return AlphaMask(mask.width, mask.height, alpha)
    }

    /**
     * Fills, or clears when [add] is false, the inside of [polygon] by the even-odd rule. Pixels outside
     * the polygon keep their alpha. Fewer than three points change nothing.
     */
    fun lasso(
        mask: AlphaMask,
        polygon: List<NormalizedPoint>,
        add: Boolean,
    ): AlphaMask {
        val alpha = mask.alpha.copyOf()
        if (polygon.size < 3) return AlphaMask(mask.width, mask.height, alpha)
        val xs = DoubleArray(polygon.size) { polygon[it].x.toDouble() * mask.width }
        val ys = DoubleArray(polygon.size) { polygon[it].y.toDouble() * mask.height }
        val value = if (add) OPAQUE else CLEAR
        val crossings = DoubleArray(polygon.size)
        for (row in 0 until mask.height) {
            val count = rowCrossings(xs, ys, scanY = row + 0.5, into = crossings)
            crossings.sort(0, count)
            var pair = 0
            while (pair + 1 < count) {
                val start = ceil(crossings[pair] - 0.5).toInt().coerceAtLeast(0)
                val end = (ceil(crossings[pair + 1] - 0.5).toInt() - 1).coerceAtMost(mask.width - 1)
                for (x in start..end) alpha[row * mask.width + x] = value
                pair += 2
            }
        }
        return AlphaMask(mask.width, mask.height, alpha)
    }

    /**
     * Softens the edge with a box blur of [radiusPx], horizontal then vertical, clamping at the borders.
     * A radius beyond the mask's long edge is treated as the long edge.
     */
    fun feather(
        mask: AlphaMask,
        radiusPx: Int = 1,
    ): AlphaMask {
        require(radiusPx >= 0) { "radiusPx must not be negative, not $radiusPx" }
        if (radiusPx == 0 || mask.width == 0 || mask.height == 0) {
            return AlphaMask(mask.width, mask.height, mask.alpha.copyOf())
        }
        val width = mask.width
        val height = mask.height
        val radius = radiusPx.coerceAtMost(max(width, height))
        val window = 2 * radius + 1
        val horizontal = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var sum = 0
                for (offset in -radius..radius) sum += mask[(x + offset).coerceIn(0, width - 1), y]
                horizontal[y * width + x] = ((sum + window / 2) / window).toByte()
            }
        }
        val alpha = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var sum = 0
                for (offset in -radius..radius) {
                    sum += horizontal[(y + offset).coerceIn(0, height - 1) * width + x].toInt() and 0xFF
                }
                alpha[y * width + x] = ((sum + window / 2) / window).toByte()
            }
        }
        return AlphaMask(width, height, alpha)
    }

    private fun stampDisc(
        alpha: ByteArray,
        width: Int,
        height: Int,
        center: NormalizedPoint,
        radius: Double,
        value: Byte,
    ) {
        val centerX = center.x.toDouble() * width
        val centerY = center.y.toDouble() * height
        val radiusSquared = radius * radius
        val top = floor(centerY - radius).toInt().coerceAtLeast(0)
        val bottom = ceil(centerY + radius).toInt().coerceAtMost(height - 1)
        val left = floor(centerX - radius).toInt().coerceAtLeast(0)
        val right = ceil(centerX + radius).toInt().coerceAtMost(width - 1)
        for (y in top..bottom) {
            val dy = y + 0.5 - centerY
            for (x in left..right) {
                val dx = x + 0.5 - centerX
                if (dx * dx + dy * dy <= radiusSquared) alpha[y * width + x] = value
            }
        }
    }

    /** Writes the x of every edge crossing the horizontal line [scanY] into [into]; returns how many there are. */
    private fun rowCrossings(
        xs: DoubleArray,
        ys: DoubleArray,
        scanY: Double,
        into: DoubleArray,
    ): Int {
        var count = 0
        for (i in xs.indices) {
            val j = (i + 1) % xs.size
            val y0 = ys[i]
            val y1 = ys[j]
            val crosses = (y0 <= scanY && scanY < y1) || (y1 <= scanY && scanY < y0)
            if (!crosses) continue
            into[count] = xs[i] + (scanY - y0) * (xs[j] - xs[i]) / (y1 - y0)
            count++
        }
        return count
    }
}
