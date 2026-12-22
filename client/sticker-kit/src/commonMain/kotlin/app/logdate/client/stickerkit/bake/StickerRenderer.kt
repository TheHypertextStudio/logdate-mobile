package app.logdate.client.stickerkit.bake

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.client.stickerkit.StickerOutline
import app.logdate.client.stickerkit.render.drawSticker
import app.logdate.shared.model.stickers.StickerStyle

/** Draws a sticker into a new transparent square bitmap through the shared draw function. */
internal object StickerRenderer {
    /**
     * Bump whenever drawing or artwork decoding changes (for example the decode cap), so baked images from older code are not reused.
     * It stays 1 until the kit's first release, because baked files from unreleased builds need no invalidation.
     */
    const val VERSION: Int = 1

    fun render(
        artwork: ImageBitmap,
        outline: StickerOutline,
        style: StickerStyle,
        sizePx: Int,
    ): ImageBitmap {
        val image = ImageBitmap(sizePx, sizePx, ImageBitmapConfig.Argb8888, hasAlpha = true)
        val size = Size(sizePx.toFloat(), sizePx.toFloat())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), size) {
            drawSticker(artwork, outline, style)
        }
        return image
    }
}
