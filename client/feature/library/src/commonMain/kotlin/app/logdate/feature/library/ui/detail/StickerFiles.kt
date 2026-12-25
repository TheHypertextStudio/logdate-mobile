package app.logdate.feature.library.ui.detail

import app.logdate.client.stickerkit.BakeFormat
import app.logdate.client.stickerkit.StickerBaker
import app.logdate.feature.postcards.ui.CanvasImageFiles
import app.logdate.shared.model.stickers.Sticker
import org.jetbrains.compose.resources.decodeToImageBitmap

/** Makes a picture of a sticker as it looks in LogDate, with nothing around it, for other apps to open. */
class StickerFiles(
    private val baker: StickerBaker,
    private val files: CanvasImageFiles,
) {
    /** Returns the picture's file address, or null when it can't be made. */
    suspend fun write(sticker: Sticker): String? {
        val baked = baker.bake(sticker.artwork, sticker.style, SHARED_SIDE_PX, BakeFormat.PNG) ?: return null
        return files.write("logdate-sticker-${sticker.id}", baked.bytes.decodeToImageBitmap(), isPhotographic = false)
    }

    private companion object {
        /** As large as a sticker's artwork ever is. */
        const val SHARED_SIDE_PX = 1024
    }
}
