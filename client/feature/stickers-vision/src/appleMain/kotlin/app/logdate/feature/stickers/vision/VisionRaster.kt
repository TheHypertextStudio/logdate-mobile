package app.logdate.feature.stickers.vision

import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease

/**
 * A photo decoded for segmentation: upright, sRGB, premultiplied RGBA8888 with `width * 4` bytes per row.
 * [image] is the same pixels for Vision; [close] releases it.
 */
class VisionRaster internal constructor(
    val width: Int,
    val height: Int,
    val rgba: ByteArray,
    internal val image: CGImageRef,
) : AutoCloseable {
    internal var isClosed = false
        private set

    override fun close() {
        if (isClosed) return
        isClosed = true
        CGImageRelease(image)
    }
}
