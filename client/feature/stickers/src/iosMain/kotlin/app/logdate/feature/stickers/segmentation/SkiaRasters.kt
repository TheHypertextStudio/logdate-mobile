package app.logdate.feature.stickers.segmentation

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/**
 * Skia conversions for iOS rasters. iOS has no lossless WebP encoder (ImageIO cannot write WebP and
 * Skia's WebP encoder is lossy), so artwork is encoded as PNG.
 */
internal object SkiaRasters {
    /** Compose copies the pixels into its own bitmap, so the Skia image is released straight away. */
    fun toImageBitmap(raster: RgbaRaster): ImageBitmap {
        val image = toImage(raster)
        try {
            return image.toComposeImageBitmap()
        } finally {
            image.close()
        }
    }

    fun encodePng(raster: RgbaRaster): ByteArray? {
        val image = toImage(raster)
        try {
            val data = image.encodeToData(EncodedImageFormat.PNG) ?: return null
            try {
                return data.bytes
            } finally {
                data.close()
            }
        } finally {
            image.close()
        }
    }

    private fun toImage(raster: RgbaRaster): Image =
        Image.makeRaster(
            ImageInfo(raster.width, raster.height, ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.sRGB),
            raster.pixels,
            raster.width * 4,
        )
}
