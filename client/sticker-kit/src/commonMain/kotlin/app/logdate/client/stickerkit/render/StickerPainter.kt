package app.logdate.client.stickerkit.render

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.painter.Painter
import app.logdate.client.stickerkit.StickerOutline
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle

/** Paints a loaded sticker. Its intrinsic size is the whole sticker in artwork pixels, so it sizes like an image. */
internal class StickerPainter(
    private val artwork: ImageBitmap,
    private val outline: StickerOutline,
    private val style: StickerStyle,
) : Painter() {
    override val intrinsicSize: Size = StickerGeometry.intrinsicSize(artwork.width, artwork.height, style)

    override fun DrawScope.onDraw() {
        drawSticker(artwork, outline, style)
    }
}

/**
 * Paints the sticker's backing shape in a quiet surface color while its artwork loads or when it
 * cannot load. Known artwork sizes give the placeholder the sticker's own intrinsic size, so the
 * layout does not jump; unknown sizes (migrated stickers) draw a square in whatever space the
 * caller gives.
 */
internal class StickerPlaceholderPainter(
    artworkWidth: Int,
    artworkHeight: Int,
    private val style: StickerStyle,
    private val color: Color,
) : Painter() {
    private val known = artworkWidth > 0 && artworkHeight > 0
    private val width = if (known) artworkWidth else 1
    private val height = if (known) artworkHeight else 1

    override val intrinsicSize: Size =
        if (known) StickerGeometry.intrinsicSize(artworkWidth, artworkHeight, style) else Size.Unspecified

    override fun DrawScope.onDraw() {
        val layout = StickerGeometry.layout(size, width, height, style)
        if (layout.boxRect.isEmpty) return
        val shape =
            when (style.shape) {
                StickerShape.CIRCLE -> StickerShapePaths.circle(layout.boxRect.size)
                StickerShape.SCALLOP -> StickerShapePaths.scallop(layout.boxRect.size)
                else -> StickerShapePaths.roundedSquare(layout.boxRect.size)
            }
        shape.translate(layout.boxRect.topLeft)
        rotate(layout.tilt, layout.boxCenter) { drawPath(shape, color) }
    }
}
