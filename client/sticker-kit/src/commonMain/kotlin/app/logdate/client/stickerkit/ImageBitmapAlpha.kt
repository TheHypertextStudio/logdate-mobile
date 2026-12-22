package app.logdate.client.stickerkit

import androidx.compose.ui.graphics.ImageBitmap

/**
 * The alpha channel of this bitmap as an [AlphaMask], read with a single `readPixels` call for
 * the whole bitmap. A hardware bitmap on Android works too, and is copied once.
 */
fun ImageBitmap.toAlphaMask(): AlphaMask {
    if (width == 0 || height == 0) return AlphaMask.empty(width, height)
    val pixels = IntArray(width * height)
    readPixels(pixels, startX = 0, startY = 0, width = width, height = height)
    return AlphaMask(width, height, ByteArray(pixels.size) { (pixels[it] ushr ALPHA_SHIFT).toByte() })
}

private const val ALPHA_SHIFT = 24
