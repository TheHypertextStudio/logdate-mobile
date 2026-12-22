package app.logdate.feature.stickers.vision

/** Conversions from pixel-buffer rows, which may be padded, to packed 8-bit masks. */
object PixelRows {
    /** Copies the first [width] bytes of each row. */
    fun packBytes(
        rows: ByteArray,
        bytesPerRow: Int,
        width: Int,
        height: Int,
    ): ByteArray {
        require(bytesPerRow >= width && rows.size >= bytesPerRow * height) { "Rows are too short for ${width}x$height" }
        val packed = ByteArray(width * height)
        for (y in 0 until height) {
            rows.copyInto(packed, destinationOffset = y * width, startIndex = y * bytesPerRow, endIndex = y * bytesPerRow + width)
        }
        return packed
    }

    /** Converts little-endian 32-bit float coverage (0..1) to 8-bit alpha. */
    fun floatsToAlpha(
        rows: ByteArray,
        bytesPerRow: Int,
        width: Int,
        height: Int,
    ): ByteArray {
        require(bytesPerRow >= width * 4 && rows.size >= bytesPerRow * height) { "Rows are too short for ${width}x$height floats" }
        val alpha = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val offset = y * bytesPerRow + x * 4
                val bits =
                    (rows[offset].toInt() and 0xFF) or
                        ((rows[offset + 1].toInt() and 0xFF) shl 8) or
                        ((rows[offset + 2].toInt() and 0xFF) shl 16) or
                        ((rows[offset + 3].toInt() and 0xFF) shl 24)
                alpha[y * width + x] = coverageToAlpha(Float.fromBits(bits)).toByte()
            }
        }
        return alpha
    }

    fun coverageToAlpha(coverage: Float): Int = if (coverage.isNaN()) 0 else (coverage.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
}
