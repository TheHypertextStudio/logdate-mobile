package app.logdate.client.stickerkit.bake

import androidx.compose.ui.graphics.ImageBitmap
import app.logdate.client.stickerkit.BakeFormat

/** Encodes a rendered sticker with transparency, or returns null when the platform encoder fails. */
internal fun interface StickerImageEncoder {
    fun encode(
        image: ImageBitmap,
        format: BakeFormat,
    ): ByteArray?
}

/** Android uses Bitmap.compress (lossless WebP); iOS and desktop use Skia (lossy WebP). */
internal expect fun platformStickerImageEncoder(): StickerImageEncoder
