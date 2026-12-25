package app.logdate.feature.postcards.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.PostcardDocument
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Colors taken from the first photos on [document], to go behind them. Empty until they are read. */
@Composable
internal fun rememberPhotoColors(document: PostcardDocument): List<String> {
    val context = LocalPlatformContext.current
    val uris =
        document.elements
            .filterIsInstance<CanvasElement.Photo>()
            .map { it.mediaUri }
            .distinct()
            .take(PHOTOS_READ)
    val colors by produceState(emptyList<String>(), uris) {
        value =
            withContext(Dispatchers.Default) {
                uris
                    .mapNotNull { loadPicture(context, it, COLOR_PICTURE_PX, forBitmap = true) }
                    .flatMap { mainColors(it.pixels(), COLORS_PER_PHOTO) }
                    .distinctFrom(MIN_DIFFERENCE)
                    .take(COLORS_SHOWN)
                    .map(::hexOf)
            }
    }
    return colors
}

private fun Painter.pixels(): List<Color> {
    val bitmap = ImageBitmap(COLOR_PICTURE_PX, COLOR_PICTURE_PX)
    val size = Size(COLOR_PICTURE_PX.toFloat(), COLOR_PICTURE_PX.toFloat())
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), size) { draw(size) }
    val map = bitmap.toPixelMap()
    return (0 until COLOR_PICTURE_PX).flatMap { y -> (0 until COLOR_PICTURE_PX).map { x -> map[x, y] } }
}

/** The [count] colors that cover the most of [pixels], counting shades that look alike as one. */
internal fun mainColors(
    pixels: List<Color>,
    count: Int,
): List<Color> =
    pixels
        .groupBy { Triple((it.red * SHADES).toInt(), (it.green * SHADES).toInt(), (it.blue * SHADES).toInt()) }
        .values
        .sortedByDescending { it.size }
        .map { alike -> Color(alike.averageOf { it.red }, alike.averageOf { it.green }, alike.averageOf { it.blue }) }
        .distinctFrom(MIN_DIFFERENCE)
        .take(count)

private fun List<Color>.averageOf(channel: (Color) -> Float): Float = sumOf { channel(it).toDouble() }.toFloat() / size

/** Leaves out colors that are nearly the same as an earlier one. */
private fun List<Color>.distinctFrom(difference: Float): List<Color> =
    fold(emptyList()) { kept, color ->
        val isNew = kept.none { abs(it.red - color.red) + abs(it.green - color.green) + abs(it.blue - color.blue) < difference }
        if (isNew) kept + color else kept
    }

private const val PHOTOS_READ = 6
private const val COLORS_PER_PHOTO = 3
private const val COLORS_SHOWN = 8
private const val COLOR_PICTURE_PX = 32

/** How many steps of each channel count as different while looking for the main colors. */
private const val SHADES = 6

/** How far apart two colors are, over all three channels, before both are worth offering. */
private const val MIN_DIFFERENCE = 0.24f
