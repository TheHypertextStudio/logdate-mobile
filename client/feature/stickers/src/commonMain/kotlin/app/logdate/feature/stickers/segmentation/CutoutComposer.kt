package app.logdate.feature.stickers.segmentation

import app.logdate.client.stickerkit.AlphaMask
import app.logdate.client.stickerkit.MaskBounds
import kotlin.math.max
import kotlin.math.roundToInt

/** Sticker artwork before encoding, with its mask trimmed and scaled the same way. */
class ComposedCutout(
    val raster: RgbaRaster,
    val mask: AlphaMask,
)

/**
 * Turns a photo and a mask of the same size into sticker artwork. The mask becomes the alpha channel,
 * the result is trimmed to every pixel with any alpha plus [TRIM_PADDING_PX], and an area average reduces
 * the long edge to at most the requested size. Android and iOS share this code, so a mask gives the same
 * artwork pixels on both.
 */
object CutoutComposer {
    const val TRIM_PADDING_PX: Int = 2

    fun compose(
        source: RgbaRaster,
        mask: AlphaMask,
        maxLongEdgePx: Int,
    ): ComposedCutout? {
        require(source.width == mask.width && source.height == mask.height) {
            "The mask is ${mask.width}x${mask.height} but the image is ${source.width}x${source.height}"
        }
        require(maxLongEdgePx > 0) { "maxLongEdgePx must be positive, not $maxLongEdgePx" }
        val visible = mask.bounds(threshold = 1) ?: return null
        val box =
            MaskBounds(
                left = (visible.left - TRIM_PADDING_PX).coerceAtLeast(0),
                top = (visible.top - TRIM_PADDING_PX).coerceAtLeast(0),
                right = (visible.right + TRIM_PADDING_PX).coerceAtMost(mask.width),
                bottom = (visible.bottom + TRIM_PADDING_PX).coerceAtMost(mask.height),
            )
        val trimmed = applyMask(source, mask, box)
        val width = trimmed.raster.width
        val height = trimmed.raster.height
        val size = fitLongEdge(width, height, maxLongEdgePx)
        if (size.width == width && size.height == height) return trimmed
        return ComposedCutout(
            raster = RgbaRaster(size.width, size.height, boxDownscale(trimmed.raster.pixels, width, height, size, channels = 4)),
            mask = AlphaMask(size.width, size.height, boxDownscale(trimmed.mask.alpha, width, height, size, channels = 1)),
        )
    }

    private fun applyMask(
        source: RgbaRaster,
        mask: AlphaMask,
        box: MaskBounds,
    ): ComposedCutout {
        val width = box.right - box.left
        val height = box.bottom - box.top
        val pixels = ByteArray(width * height * 4)
        val alpha = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val coverage = mask[box.left + x, box.top + y]
                alpha[y * width + x] = coverage.toByte()
                val from = ((box.top + y) * source.width + box.left + x) * 4
                val to = (y * width + x) * 4
                for (channel in 0 until 4) {
                    pixels[to + channel] = scale(source.pixels[from + channel].toInt() and 0xFF, coverage).toByte()
                }
            }
        }
        return ComposedCutout(RgbaRaster(width, height, pixels), AlphaMask(width, height, alpha))
    }

    private fun scale(
        value: Int,
        coverage: Int,
    ): Int = (value * coverage + 127) / 255
}

internal data class PixelSize(
    val width: Int,
    val height: Int,
)

/** The size with the same aspect ratio whose long edge is at most [maxLongEdgePx]; never larger than the input. */
internal fun fitLongEdge(
    width: Int,
    height: Int,
    maxLongEdgePx: Int,
): PixelSize {
    val longEdge = max(width, height)
    if (longEdge <= maxLongEdgePx) return PixelSize(width, height)
    val scale = maxLongEdgePx.toDouble() / longEdge
    return PixelSize(
        width = (width * scale).roundToInt().coerceIn(1, maxLongEdgePx),
        height = (height * scale).roundToInt().coerceIn(1, maxLongEdgePx),
    )
}

/** Area-average downscale of row-major pixels of [channels] bytes each. */
internal fun boxDownscale(
    source: ByteArray,
    sourceWidth: Int,
    sourceHeight: Int,
    target: PixelSize,
    channels: Int,
): ByteArray {
    val out = ByteArray(target.width * target.height * channels)
    for (ty in 0 until target.height) {
        val y0 = ty * sourceHeight / target.height
        val y1 = max(y0 + 1, (ty + 1) * sourceHeight / target.height)
        for (tx in 0 until target.width) {
            val x0 = tx * sourceWidth / target.width
            val x1 = max(x0 + 1, (tx + 1) * sourceWidth / target.width)
            val count = (y1 - y0) * (x1 - x0)
            for (channel in 0 until channels) {
                var sum = 0
                for (y in y0 until y1) {
                    for (x in x0 until x1) sum += source[(y * sourceWidth + x) * channels + channel].toInt() and 0xFF
                }
                out[(ty * target.width + tx) * channels + channel] = ((sum + count / 2) / count).toByte()
            }
        }
    }
    return out
}
