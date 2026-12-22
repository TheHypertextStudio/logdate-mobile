package app.logdate.client.stickerkit.bake

import androidx.compose.ui.graphics.asSkiaBitmap
import app.logdate.client.stickerkit.BakeFormat
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/** Highest quality; PNG ignores it, and Skia's WebP stays lossy at any quality. */
private const val QUALITY = 100

internal actual fun platformStickerImageEncoder(): StickerImageEncoder =
    StickerImageEncoder { image, format ->
        val encoded =
            when (format) {
                BakeFormat.PNG -> EncodedImageFormat.PNG
                BakeFormat.WEBP -> EncodedImageFormat.WEBP
            }
        Image.makeFromBitmap(image.asSkiaBitmap()).use { skia -> skia.encodeToData(encoded, QUALITY)?.use { it.bytes } }
    }
