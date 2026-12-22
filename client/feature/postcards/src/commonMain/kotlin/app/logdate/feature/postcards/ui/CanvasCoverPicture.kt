@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import app.logdate.feature.postcards.memories.CanvasCover
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.ElementSize
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.exportArea
import coil3.PlatformContext
import kotlin.math.ceil

/**
 * The first slide of [cover], drawn like the saved image and filling the size it is given.
 *
 * Where that size is a little off its shape, a slide with a size of its own is cropped, and a free
 * postcard shows more of its background.
 */
@Composable
fun CanvasCoverPicture(
    cover: CanvasCover,
    modifier: Modifier = Modifier,
) {
    val painter = rememberCanvasPainter()
    val images = rememberCanvasImages(cover.document, cover.stickerUris, maxPx = COVER_PICTURE_PX)
    Spacer(modifier.drawBehind { drawCover(cover.document, painter, images) })
}

/** The first slide of [cover] as one picture, for drawing about [sidePx] large. Its photos are all loaded. */
suspend fun loadCanvasCover(
    context: PlatformContext,
    cover: CanvasCover,
    painter: CanvasPainter,
    sidePx: Int,
): Painter {
    val images = loadSmallCanvasImages(context, cover.document.elements, cover.stickerUris, sidePx)
    return object : Painter() {
        override val intrinsicSize = Size(sidePx * cover.shape, sidePx.toFloat())

        override fun DrawScope.onDraw() = drawCover(cover.document, painter, images)
    }
}

private fun DrawScope.drawCover(
    document: PostcardDocument,
    painter: CanvasPainter,
    images: CanvasImages,
) {
    if (size.minDimension <= 0f) return
    val content = if (document.frame.isFree) painter.contentArea(document) else null
    val area = document.frame.exportArea(0, content).withRatio(size.width / size.height, crop = !document.frame.isFree)
    with(painter) { drawDocument(document, area, images) }
}

/** This area cut down, or extended when it is not [crop]ped, to be [ratio] times as wide as it is tall. */
internal fun CanvasArea.withRatio(
    ratio: Float,
    crop: Boolean,
): CanvasArea {
    val keepsWidth = (ratio > width / height) == crop
    val newWidth = if (keepsWidth) width else height * ratio
    val newHeight = if (keepsWidth) width / ratio else height
    val centerX = (left + right) / 2
    val centerY = (top + bottom) / 2
    return CanvasArea(centerX - newWidth / 2, centerY - newHeight / 2, centerX + newWidth / 2, centerY + newHeight / 2)
}

/**
 * Width over height of the first slide.
 *
 * A free postcard is as large as what is on it. Its words are not measured but estimated here, because
 * measuring needs a screen, so its shape can be slightly off. It is drawn with a little more background then.
 */
internal fun PostcardDocument.coverShape(): Float {
    val content =
        if (frame.isFree) {
            elements.map { it.area(it.size(CanvasElement.Text::estimatedSize)) }.reduceOrNull(CanvasArea::union)
        } else {
            null
        }
    val area = frame.exportArea(0, content)
    return (area.width / area.height).coerceIn(CanvasSize.MIN_RATIO, CanvasSize.MAX_RATIO)
}

private fun CanvasElement.Text.estimatedSize(): ElementSize {
    val letter = fontSize * LETTER_WIDTH
    val lines = content.lines().map { it.length * letter }
    return ElementSize(
        width = (lines.maxOrNull() ?: 0f).coerceAtMost(width),
        height = lines.sumOf { ceil(it / width).toInt().coerceAtLeast(1) } * fontSize * LINE_HEIGHT,
    )
}

/** Sharp enough for the largest tile in a grid, without keeping full-screen photos for each one. */
private const val COVER_PICTURE_PX = 640

/** About how wide a letter is, as a share of the font size. */
private const val LETTER_WIDTH = 0.5f
