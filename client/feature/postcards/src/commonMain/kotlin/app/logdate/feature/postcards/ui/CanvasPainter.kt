package app.logdate.feature.postcards.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.ElementSize
import app.logdate.feature.postcards.model.PhotoPaper
import app.logdate.feature.postcards.model.PhotoSpread
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.paper
import app.logdate.shared.model.PhotoPresentation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.uuid.Uuid

/** The pictures a canvas draws. A photo that isn't here yet draws as a plain box of its own size. */
interface CanvasImages {
    fun photo(uri: String): Painter?

    fun sticker(ref: Uuid): Painter?

    /** How far the picture at [uri] has faded in over its box, from 0 to 1. */
    fun visibility(uri: String): Float = 1f

    /** The same for a sticker. */
    fun stickerVisibility(ref: Uuid): Float = 1f

    /** What to draw in the box of a photo that can't be read, or null to leave it plain. */
    fun unavailableMark(uri: String): Painter? = null
}

/**
 * Draws canvas elements. The editor, the slide strip and exported images all draw through this class, so a
 * saved image matches what was on screen.
 *
 * Everything is measured and drawn in canvas units: one unit is one pixel of the [DrawScope] it draws into,
 * and callers scale that scope. Text is measured at a density of 1, so line breaks never depend on the
 * screen or on someone's font size setting.
 */
class CanvasPainter(
    private val textMeasurer: TextMeasurer,
    val fonts: Map<String, FontFamily>,
) {
    /** The size [element] takes before its transform. */
    fun size(element: CanvasElement): ElementSize =
        element.size { text -> measure(text).size.let { ElementSize(it.width.toFloat(), it.height.toFloat()) } }

    /** The upright area [element] covers once it is turned and scaled. */
    fun area(element: CanvasElement): CanvasArea = element.area(size(element))

    /** The area everything on [document] covers, or null when it is empty. */
    fun contentArea(document: PostcardDocument): CanvasArea? = document.elements.map(::area).reduceOrNull(CanvasArea::union)

    /** Draws [document]'s background and elements, clipped to [area], filling this scope. */
    fun DrawScope.drawDocument(
        document: PostcardDocument,
        area: CanvasArea,
        images: CanvasImages,
    ) {
        // A free postcard has no edges of its own, so its background fills whatever it is drawn into.
        val slides = if (document.frame.isFree) listOf(area) else document.slideAreas(content = null)
        document.background.paper?.let { drawRect(parseColor(it)) }
        val scale = this.size.width / area.width
        clipRect {
            withTransform({
                scale(scale, scale, Offset.Zero)
                translate(-area.left, -area.top)
            }) {
                drawBackdrop(document, slides, images)
                document.elements.sortedBy { it.zIndex }.forEach { element ->
                    drawPlaced(element, images)
                }
            }
        }
    }

    /**
     * Draws the background of [slides] and what is drawn on it, in canvas units.
     *
     * @param unfinished a stroke or shape still being drawn on the background
     */
    fun DrawScope.drawBackdrop(
        document: PostcardDocument,
        slides: List<CanvasArea>,
        images: CanvasImages,
        unfinished: CanvasElement? = null,
    ) {
        val whole = slides.reduce(CanvasArea::union).toRect()
        when (val background = document.background) {
            is CanvasBackground.SolidColor -> {
                drawRect(parseColor(background.value), whole.topLeft, whole.size)
            }

            is CanvasBackground.Gradient -> {
                val stops = background.stops.map { it.position to parseColor(it.color) }.toTypedArray()
                if (stops.size >= 2) {
                    drawRect(Brush.verticalGradient(*stops, startY = whole.top, endY = whole.bottom), whole.topLeft, whole.size)
                } else {
                    drawRect(stops.firstOrNull()?.second ?: Color.White, whole.topLeft, whole.size)
                }
            }

            is CanvasBackground.Photo -> {
                val paper = parseColor(background.paper)
                drawRect(paper, whole.topLeft, whole.size)
                val picture = images.photo(background.mediaUri)
                val visibility = images.visibility(background.mediaUri)
                val areas = if (background.spread == PhotoSpread.ACROSS) listOf(whole) else slides.map { it.toRect() }
                areas.forEach { drawPicture(picture, it, crop = true, visibility = visibility, box = null) }
                drawRect(paper, whole.topLeft, whole.size, alpha = background.fade)
            }
        }
        if (document.backgroundDrawing.isEmpty() && unfinished == null) return
        clipRect(whole.left, whole.top, whole.right, whole.bottom) {
            document.backgroundDrawing.forEach { drawPlaced(it, images) }
            unfinished?.let { drawPlaced(it, images) }
        }
    }

    /** Draws [element] where it sits on the canvas, turned and scaled. */
    fun DrawScope.drawPlaced(
        element: CanvasElement,
        images: CanvasImages,
    ) {
        val elementSize = size(element)
        val transform = element.transform
        val pivot = Offset(elementSize.width / 2, elementSize.height / 2)
        withTransform({
            translate(transform.x, transform.y)
            rotate(transform.rotation, pivot)
            scale(transform.scaleX, transform.scaleY, pivot)
        }) {
            drawElement(element, images)
        }
    }

    /** Draws [element] at the origin, without its transform. */
    fun DrawScope.drawElement(
        element: CanvasElement,
        images: CanvasImages,
    ) {
        when (element) {
            is CanvasElement.Photo -> {
                drawPhoto(element, images)
            }

            is CanvasElement.Text -> {
                drawText(measure(element))
            }

            is CanvasElement.Ink -> {
                drawInk(element)
            }

            is CanvasElement.Shape -> {
                drawShape(element)
            }

            is CanvasElement.Sticker -> {
                drawPicture(
                    images.sticker(element.stickerRef),
                    Rect(0f, 0f, STICKER_SIZE, STICKER_SIZE),
                    crop = false,
                    visibility = images.stickerVisibility(element.stickerRef),
                )
            }
        }
    }

    private fun DrawScope.drawPhoto(
        element: CanvasElement.Photo,
        images: CanvasImages,
    ) {
        val picture = images.photo(element.mediaUri)
        val visibility = images.visibility(element.mediaUri)
        val unavailable = images.unavailableMark(element.mediaUri)
        when (element.presentation) {
            PhotoPresentation.EdgeToEdge -> {
                val bounds = Rect(0f, 0f, element.width, element.height)
                drawPicture(picture, bounds, crop = true, visibility = visibility, unavailable = unavailable)
                if (element.caption.isNotBlank()) {
                    val textSize = captionSize(minOf(element.width, element.height * CanvasPaint.WIDEST_CAPTION))
                    val inset = textSize * 0.8f
                    val text = measureCaption(element.caption, CanvasPaint.onShade, textSize, element.width - 2 * inset)
                    val shadeTop = (bounds.bottom - text.size.height - 4 * inset).coerceAtLeast(0f)
                    drawRect(
                        brush = Brush.verticalGradient(listOf(Color.Transparent, CanvasPaint.shade), shadeTop, bounds.bottom),
                        topLeft = Offset(0f, shadeTop),
                        size = Size(bounds.width, bounds.bottom - shadeTop),
                    )
                    drawText(text, topLeft = Offset(inset, bounds.bottom - inset - text.size.height))
                }
            }

            PhotoPresentation.Framed -> {
                val paper = PhotoPaper.around(element.width)
                val sheet = Size(element.width + 2 * paper.border, element.height + paper.border + paper.caption)
                drawPaper(sheet)
                val bounds = Rect(Offset(paper.border, paper.border), Size(element.width, element.height))
                drawPicture(picture, bounds, crop = true, visibility = visibility, unavailable = unavailable)
                if (element.caption.isNotBlank()) {
                    val text = measureCaption(element.caption, CanvasPaint.onPaper, captionSize(element.width), element.width, maxLines = 1)
                    drawText(
                        text,
                        topLeft =
                            Offset(
                                (sheet.width - text.size.width) / 2,
                                paper.border + element.height + (paper.caption - text.size.height) / 2,
                            ),
                    )
                }
            }
        }
    }

    private fun measure(element: CanvasElement.Text): TextLayoutResult =
        measureText(element.content, parseColor(element.color), element.fontFamily, element.fontSize, element.width)

    private fun measureCaption(
        caption: String,
        color: Color,
        size: Float,
        width: Float,
        maxLines: Int = CAPTION_LINES,
    ): TextLayoutResult = measureText(caption, color, FontChoice.CAVEAT.id, size, width, maxLines)

    private fun measureText(
        text: String,
        color: Color,
        font: String,
        size: Float,
        width: Float,
        maxLines: Int = Int.MAX_VALUE,
    ): TextLayoutResult =
        textMeasurer.measure(
            text = text,
            style =
                TextStyle(
                    color = color,
                    fontSize = size.sp,
                    lineHeight = (size * LINE_HEIGHT).sp,
                    fontFamily = fonts[font],
                    // Words start on the side their own language does, on every device.
                    textDirection = TextDirection.Content,
                ),
            overflow = TextOverflow.Ellipsis,
            maxLines = maxLines,
            constraints = Constraints(maxWidth = ceil(width).toInt().coerceAtLeast(1)),
            density = UnitDensity,
            layoutDirection = LayoutDirection.Ltr,
        )

    private fun captionSize(pictureWidth: Float): Float = pictureWidth * CAPTION_SHARE

    private companion object {
        val UnitDensity = Density(density = 1f, fontScale = 1f)
        const val CAPTION_SHARE = 0.085f
        const val CAPTION_LINES = 3
    }
}

/** The size this takes before its transform. Only words need measuring, which [textSize] does. */
internal fun CanvasElement.size(textSize: (CanvasElement.Text) -> ElementSize): ElementSize =
    when (this) {
        is CanvasElement.Photo -> {
            when (presentation) {
                PhotoPresentation.EdgeToEdge -> {
                    ElementSize(width, height)
                }

                PhotoPresentation.Framed -> {
                    val paper = PhotoPaper.around(width)
                    ElementSize(width + 2 * paper.border, height + paper.border + paper.caption)
                }
            }
        }

        is CanvasElement.Text -> {
            textSize(this)
        }

        is CanvasElement.Ink -> {
            ElementSize(
                (points.maxOfOrNull { it.x } ?: 0f).coerceAtLeast(MIN_INK_BOUNDS),
                (points.maxOfOrNull { it.y } ?: 0f).coerceAtLeast(MIN_INK_BOUNDS),
            )
        }

        is CanvasElement.Shape -> {
            ElementSize(width, height)
        }

        is CanvasElement.Sticker -> {
            ElementSize(STICKER_SIZE, STICKER_SIZE)
        }
    }

/** The upright area this covers at [size], once it is turned and scaled. */
internal fun CanvasElement.area(size: ElementSize): CanvasArea {
    val radians = transform.rotation * PI.toFloat() / 180f
    val width = size.width * transform.scaleX
    val height = size.height * transform.scaleY
    val halfWidth = (abs(width * cos(radians)) + abs(height * sin(radians))) / 2
    val halfHeight = (abs(width * sin(radians)) + abs(height * cos(radians))) / 2
    val centerX = transform.x + size.width / 2
    val centerY = transform.y + size.height / 2
    return CanvasArea(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight)
}

private fun CanvasArea.toRect(): Rect = Rect(left, top, right, bottom)

internal const val STICKER_SIZE = 80f
private const val MIN_INK_BOUNDS = 20f

/** Line height as a share of the font size. */
internal const val LINE_HEIGHT = 1.15f

/** Parses a hex color string such as "#FF6B6B". Anything unreadable is black. */
internal fun parseColor(hex: String): Color {
    val cleaned = hex.removePrefix("#")
    val argb =
        when (cleaned.length) {
            6 -> "FF$cleaned".toLongOrNull(16)
            8 -> cleaned.toLongOrNull(16)
            else -> null
        }
    return argb?.let { Color(it) } ?: Color.Black
}

@Composable
fun rememberCanvasPainter(): CanvasPainter {
    val textMeasurer = rememberTextMeasurer(cacheSize = TEXT_LAYOUT_CACHE)
    val fonts = FontChoice.entries.associate { it.id to it.fontFamily() }
    return remember(textMeasurer, fonts) { CanvasPainter(textMeasurer, fonts) }
}

private const val TEXT_LAYOUT_CACHE = 64
