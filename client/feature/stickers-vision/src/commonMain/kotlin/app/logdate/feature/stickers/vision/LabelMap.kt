package app.logdate.feature.stickers.vision

import kotlin.math.floor

/** Vision's instance mask: one byte per pixel, 0 for background, otherwise the instance label. */
class LabelMap(
    val width: Int,
    val height: Int,
    val labels: ByteArray,
) {
    init {
        require(width > 0 && height > 0 && labels.size == width * height) {
            "A ${width}x$height label map needs ${width * height} bytes, not ${labels.size}"
        }
    }

    /** The label at a point given as fractions of the width and height, clamped to the map. */
    fun labelAt(
        x: Float,
        y: Float,
    ): Int {
        val column = floor(x.toDouble() * width).toInt().coerceIn(0, width - 1)
        val row = floor(y.toDouble() * height).toInt().coerceIn(0, height - 1)
        return labels[row * width + column].toInt() and 0xFF
    }
}
