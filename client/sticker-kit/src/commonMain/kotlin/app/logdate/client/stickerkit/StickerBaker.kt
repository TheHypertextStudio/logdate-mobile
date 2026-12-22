package app.logdate.client.stickerkit

import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerStyle

/**
 * Image formats a sticker can be baked to. PNG is lossless on every platform and is what share
 * and export should request. WEBP is lossless on Android and lossy on iOS and desktop, where
 * Skia offers no lossless WebP option; use it only where a target requires WebP.
 */
enum class BakeFormat(
    val mimeType: String,
) {
    PNG("image/png"),
    WEBP("image/webp"),
}

/** A styled sticker as an image file's bytes: transparent, [width] by [height] pixels. */
class BakedSticker(
    val bytes: ByteArray,
    val format: BakeFormat,
    val width: Int,
    val height: Int,
)

/**
 * Renders stickers to image files for sharing, thumbnails and export through the same drawing
 * code as [StickerImage], cached on disk by artwork, style, size and renderer version.
 */
interface StickerBaker {
    /**
     * Bakes [artwork] with [style] onto a transparent [sizePx] by [sizePx] square, fitted and
     * centered with room for its outline, tilt and shadow. Returns null when [sizePx] is
     * outside 16 to 4096, the artwork cannot be decoded, or the image cannot be encoded; each
     * reason is logged with the artwork it concerns.
     */
    suspend fun bake(
        artwork: StickerArtwork,
        style: StickerStyle,
        sizePx: Int,
        format: BakeFormat,
    ): BakedSticker?
}
