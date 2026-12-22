package app.logdate.feature.print.stickers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.client.stickerkit.StickerContour
import app.logdate.client.stickerkit.render.drawSticker
import app.logdate.client.stickerkit.toAlphaMask
import app.logdate.feature.print.card.loadCardPhoto
import app.logdate.shared.model.stickers.StickerArtwork
import coil3.PlatformContext
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * A sticker with its border, as it is printed.
 *
 * @property cut Where it is cut, as x0, y0, x1, y1 and so on, each from 0 to 1 across [image].
 */
internal class CutSticker(
    val image: ImageBitmap,
    val cut: FloatArray,
)

/** False while synced artwork hasn't reached this device, so it can't be drawn yet. */
internal val StickerArtwork.isOnDevice: Boolean get() = !uri.startsWith("http://") && !uri.startsWith("https://")

/** Draws [sticker] sharp enough for its largest size, or returns null when its artwork can't be read. */
internal suspend fun cutSticker(
    context: PlatformContext,
    sticker: SheetSticker,
): CutSticker? {
    if (!sticker.artwork.isOnDevice) return null
    val artwork = loadCardPhoto(context, sticker.artwork.uri, isForFile = true, ARTWORK_PX) ?: return null
    return withContext(Dispatchers.Default) { artwork.cutOut(sticker) }
}

private fun Painter.cutOut(sticker: SheetSticker): CutSticker {
    val artwork = drawn(intrinsicSize.width.roundToInt(), intrinsicSize.height.roundToInt()) { with(this@cutOut) { draw(size) } }
    val style = sticker.printedStyle
    val border = StickerContour.compute(artwork.toAlphaMask(), style.outlineWidth)
    val ratio = sticker.aspectRatio
    val width = (STICKER_PX * minOf(1f, ratio)).roundToInt()
    val height = (STICKER_PX / maxOf(1f, ratio)).roundToInt()
    val image = drawn(width, height) { drawSticker(artwork, border, style) }
    // The cut follows what is really there, so it is right for every shape of border.
    return CutSticker(image, StickerContour.compute(image.toAlphaMask(), outlineWidthFraction = 0f).points)
}

private fun drawn(
    width: Int,
    height: Int,
    draw: DrawScope.() -> Unit,
): ImageBitmap {
    val image = ImageBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1))
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(image.width.toFloat(), image.height.toFloat()), draw)
    return image
}

/** Every sticker of [draft] that is ready to be drawn, by its id. More are added as they finish. */
@Composable
internal fun rememberCutStickers(draft: StickerSheetDraft): Map<Uuid, CutSticker> {
    val context = LocalPlatformContext.current
    val ready = remember { mutableStateMapOf<Uuid, CutSticker>() }
    LaunchedEffect(context, draft.stickers) {
        ready.keys.retainAll(draft.stickers.map { it.id }.toSet())
        for (sticker in draft.stickers) {
            if (sticker.id !in ready) cutSticker(context, sticker)?.let { ready[sticker.id] = it }
        }
    }
    return ready
}

/** The most the sticker maker saves. */
private const val ARTWORK_PX = 1024

/** Enough for the largest sticker at 300 dots per inch. */
private const val STICKER_PX = 768
