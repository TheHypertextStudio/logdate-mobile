package app.logdate.client.stickerkit.render

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.logdate.client.stickerkit.StickerOutline
import app.logdate.shared.model.stickers.StickerStyle
import kotlin.math.roundToInt

private val ShadowColor = Color.Black.copy(alpha = 0.18f)

/**
 * Draws a sticker into this scope's whole area, fitted and centered. Layers, bottom to top: a
 * flat paper shadow (the backing, or the artwork's silhouette when there is no backing, offset
 * down and right), the backing in the outline color, an optional fill inside shaped stickers,
 * then the artwork. Circle, rounded square and scallop are sized to contain the whole artwork
 * and still draw it through the shape's clip, which removes nothing. Everything except the
 * shadow's offset is tilted around the sticker's center.
 *
 * `StickerImage` and the baker both draw through here, so a sticker looks the same on screen,
 * in shares and in exports. [outline] is the die-cut contour from `StickerContour` and is
 * ignored by other shapes. Finishes and printed labels are not drawn yet.
 */
fun DrawScope.drawSticker(
    artwork: ImageBitmap,
    outline: StickerOutline,
    style: StickerStyle,
) {
    val layout = StickerGeometry.layout(size, artwork.width, artwork.height, style)
    if (layout.boxRect.isEmpty) return
    val paths = StickerPaths.of(style.shape, layout, outline)
    if (style.shadow) {
        translate(layout.shadowOffset.x, layout.shadowOffset.y) {
            rotate(layout.tilt, layout.boxCenter) { drawShadow(artwork, layout, paths) }
        }
    }
    rotate(layout.tilt, layout.boxCenter) {
        paths.backing?.let { drawPath(it, parseStickerColor(style.outlineColor, Color.White)) }
        val clip = paths.artworkClip
        val fill = style.fillColor?.let { parseStickerColor(it, Color.Transparent) }
        if (clip != null && fill != null) drawPath(clip, fill)
        if (clip == null) {
            drawArtwork(artwork, layout.artworkRect)
        } else {
            clipPath(clip) { drawArtwork(artwork, layout.artworkRect) }
        }
    }
}

private fun DrawScope.drawShadow(
    artwork: ImageBitmap,
    layout: StickerLayout,
    paths: StickerPaths,
) {
    val backing = paths.backing
    if (backing != null) {
        drawPath(backing, ShadowColor)
        return
    }
    drawArtwork(artwork, layout.artworkRect, ColorFilter.tint(ShadowColor, BlendMode.SrcIn))
}

private fun DrawScope.drawArtwork(
    artwork: ImageBitmap,
    rect: Rect,
    colorFilter: ColorFilter? = null,
) {
    translate(rect.left, rect.top) {
        drawImage(
            image = artwork,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(artwork.width, artwork.height),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(maxOf(1, rect.width.roundToInt()), maxOf(1, rect.height.roundToInt())),
            colorFilter = colorFilter,
            filterQuality = FilterQuality.Medium,
        )
    }
}
