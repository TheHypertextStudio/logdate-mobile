package app.logdate.feature.postcards.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.exportArea
import coil3.PlatformContext
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/** Keeps finished images until they are shared or saved. */
interface CanvasImageFiles {
    /**
     * Writes [image] and returns its file address, or null when it can't be written.
     *
     * The file holds only the drawn picture. Locations, camera details and other data from the original
     * photos are never copied into it.
     *
     * @param name the file name without its extension
     * @param isPhotographic true when it holds photos, which are smaller as JPEG
     */
    suspend fun write(
        name: String,
        image: ImageBitmap,
        isPhotographic: Boolean,
    ): String?
}

/** Turns a canvas into finished image files, one per slide. */
class CanvasExporter(
    private val files: CanvasImageFiles,
) {
    /**
     * Returns the addresses of [document]'s images in slide order, or null when one could not be made.
     *
     * @param onMade told how many images are done, after each one
     */
    suspend fun export(
        document: PostcardDocument,
        stickerUris: Map<Uuid, String>,
        painter: CanvasPainter,
        context: PlatformContext,
        onMade: (Int) -> Unit = {},
    ): List<String>? =
        try {
            val isPhotographic = document.elements.any { it is CanvasElement.Photo } || document.background is CanvasBackground.Photo
            withContext(Dispatchers.Default) {
                List(document.frame.imageCount) { index ->
                    // One slide and its pictures at a time: twenty full-size slides together would not fit in memory.
                    val images = loadCanvasImages(context, document.copy(elements = painter.elementsOn(document, index)), stickerUris)
                    val name = "logdate-${document.id}-${(index + 1).toString().padStart(2, '0')}"
                    files.write(name, painter.renderImage(document, index, images), isPhotographic).also { onMade(index + 1) }
                }.takeIf { null !in it }?.filterNotNull()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("Could not make images from canvas ${document.id}", e)
            null
        }
}

/** The elements that show on image [index] of [document], including any that reach in from the slide beside it. */
private fun CanvasPainter.elementsOn(
    document: PostcardDocument,
    index: Int,
): List<CanvasElement> {
    val area = document.frame.exportArea(index, contentArea(document))
    return document.elements.filter { area(it).overlaps(area) }
}

/** Draws image [index] of [document] at its export size. */
internal fun CanvasPainter.renderImage(
    document: PostcardDocument,
    index: Int,
    images: CanvasImages,
): ImageBitmap {
    val area = document.frame.exportArea(index, contentArea(document))
    val pixels = exportPixels(area)
    val bitmap = ImageBitmap(pixels.width, pixels.height)
    CanvasDrawScope().draw(
        density = Density(1f),
        layoutDirection = LayoutDirection.Ltr,
        canvas = Canvas(bitmap),
        size = Size(pixels.width.toFloat(), pixels.height.toFloat()),
    ) {
        drawDocument(document, area, images)
    }
    return bitmap
}

/** The size in pixels an [area] is exported at: 1080 on its short side, and never past [MAX_EXPORT_EDGE]. */
internal fun exportPixels(area: CanvasArea): IntSize {
    val scale = minOf(EXPORT_SHORT_EDGE / minOf(area.width, area.height), MAX_EXPORT_EDGE / maxOf(area.width, area.height))
    return IntSize((area.width * scale).roundToInt().coerceAtLeast(1), (area.height * scale).roundToInt().coerceAtLeast(1))
}

/**
 * Whether Instagram shows this shape whole. Its feed crops anything taller than 3:4 or wider than 1.91:1,
 * and 9:16 fits a story, which holds one image.
 */
internal fun CanvasFrame.fitsInstagram(content: CanvasArea?): Boolean {
    val area = exportArea(0, content)
    val ratio = area.width / area.height
    val fitsFeed = ratio in (TALLEST_FEED_RATIO - RATIO_TOLERANCE)..(WIDEST_FEED_RATIO + RATIO_TOLERANCE)
    val fitsStory = format == CanvasFormat.POSTCARD && kotlin.math.abs(ratio - STORY_RATIO) < RATIO_TOLERANCE
    return fitsFeed || fitsStory
}

private const val EXPORT_SHORT_EDGE = 1080f
private const val MAX_EXPORT_EDGE = 4096f
private const val TALLEST_FEED_RATIO = 3f / 4
private const val WIDEST_FEED_RATIO = 1.91f
private const val STORY_RATIO = 9f / 16
private const val RATIO_TOLERANCE = 0.005f
