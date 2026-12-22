package app.logdate.client.stickerkit

/**
 * An 8-bit coverage mask with one alpha byte per pixel, stored row by row: 0 is transparent
 * and 255 is opaque. Segmentation engines produce masks, mask edits change them, and
 * [StickerContour] outlines them.
 */
class AlphaMask(
    val width: Int,
    val height: Int,
    val alpha: ByteArray,
) {
    init {
        require(alpha.size == width * height)
    }

    operator fun get(
        x: Int,
        y: Int,
    ): Int = alpha[y * width + x].toInt() and 0xFF

    /**
     * Smallest rectangle holding every pixel at or above [threshold], or null when there is none.
     * The rectangle's right and bottom edges are exclusive.
     */
    fun bounds(threshold: Int = 128): MaskBounds? {
        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                if ((alpha[row + x].toInt() and 0xFF) < threshold) continue
                left = minOf(left, x)
                right = maxOf(right, x)
                top = minOf(top, y)
                bottom = y
            }
        }
        if (right < 0) return null
        return MaskBounds(left = left, top = top, right = right + 1, bottom = bottom + 1)
    }

    fun isEmpty(threshold: Int = 128): Boolean = bounds(threshold) == null

    companion object {
        fun empty(
            width: Int,
            height: Int,
        ): AlphaMask = AlphaMask(width, height, ByteArray(width * height))
    }
}

/**
 * Pixel rectangle; [right] and [bottom] are exclusive, so width = right - left.
 * [left] and [top] are the first covered column and row.
 */
data class MaskBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)
