package app.logdate.feature.stickers.segmentation

/** Premultiplied sRGB RGBA8888 pixels, row-major, `width * 4` bytes per row with no padding. */
class RgbaRaster(
    val width: Int,
    val height: Int,
    val pixels: ByteArray,
) {
    init {
        require(width >= 0 && height >= 0 && pixels.size == width * height * 4) {
            "A ${width}x$height raster needs ${width * height * 4} bytes, not ${pixels.size}"
        }
    }
}
