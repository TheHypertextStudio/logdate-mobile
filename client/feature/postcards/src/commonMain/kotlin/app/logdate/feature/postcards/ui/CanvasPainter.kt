package app.logdate.feature.postcards.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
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
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.PhotoPaper
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.ShapeKind
import app.logdate.shared.model.PhotoPresentation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.uuid.Uuid

/**
 * The pictures a canvas draws. A photo or sticker that is missing here draws as a plain gray box.
 */
interface CanvasImages {
    fun photo(uri: String): Painter?

    fun sticker(ref: Uuid): Painter?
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
        drawBackground(document.background)
        val scale = this.size.width / area.width
        clipRect {
            withTransform({
                scale(scale, scale, Offset.Zero)
                translate(-area.left, -area.top)
            }) {
                document.elements.sortedBy { it.zIndex }.forEach { element ->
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
            }
        }
    }

    fun DrawScope.drawBackground(
        background: CanvasBackground,
        topLeft: Offset = Offset.Zero,
        size: Size = this.size,
    ) {
        when (background) {
            is CanvasBackground.SolidColor -> {
                drawRect(parseColor(background.value), topLeft, size)
            }

            is CanvasBackground.Gradient -> {
                val stops = background.stops.map { it.position to parseColor(it.color) }.toTypedArray()
                if (stops.size >= 2) {
                    val brush = Brush.verticalGradient(*stops, startY = topLeft.y, endY = topLeft.y + size.height)
                    drawRect(brush, topLeft, size)
                } else {
                    drawRect(stops.firstOrNull()?.second ?: Color.White, topLeft, size)
                }
            }
        }
    }

    /** Draws [element] at the origin, without its transform. */
    fun DrawScope.drawElement(
        element: CanvasElement,
        images: CanvasImages,
    ) {
        when (element) {
            is CanvasElement.Photo -> {
                drawPhoto(element, images.photo(element.mediaUri))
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
                )
            }
        }
    }

    private fun DrawScope.drawPhoto(
        element: CanvasElement.Photo,
        picture: Painter?,
    ) {
        when (element.presentation) {
            PhotoPresentation.EdgeToEdge -> {
                val bounds = Rect(0f, 0f, element.width, element.height)
                drawPicture(picture, bounds, crop = true)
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
                drawPicture(picture, Rect(Offset(paper.border, paper.border), Size(element.width, element.height)), crop = true)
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

    private fun DrawScope.drawPaper(sheet: Size) {
        val spread = sheet.width * 0.012f
        for (step in SHADOW_STEPS downTo 1) {
            val grow = spread * step / 2
            drawRoundRect(
                color = CanvasPaint.shadow,
                topLeft = Offset(-grow, -grow + spread),
                size = Size(sheet.width + 2 * grow, sheet.height + 2 * grow),
                cornerRadius = CornerRadius(PAPER_CORNER + grow),
            )
        }
        drawRoundRect(CanvasPaint.paper, size = sheet, cornerRadius = CornerRadius(PAPER_CORNER))
    }

    /** Draws [picture] into [bounds] in its own proportions, cropped to fill them or fitted inside. */
    private fun DrawScope.drawPicture(
        picture: Painter?,
        bounds: Rect,
        crop: Boolean,
    ) {
        if (picture == null) {
            if (crop) drawRect(CanvasPaint.missing, bounds.topLeft, bounds.size)
            return
        }
        val source = picture.intrinsicSize.takeIf { it.isUsable } ?: bounds.size
        val horizontal = bounds.width / source.width
        val vertical = bounds.height / source.height
        val scale = if (crop) maxOf(horizontal, vertical) else minOf(horizontal, vertical)
        val drawn = Size(source.width * scale, source.height * scale)
        clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) {
            translate(bounds.center.x - drawn.width / 2, bounds.center.y - drawn.height / 2) {
                with(picture) { draw(drawn) }
            }
        }
    }

    private fun DrawScope.drawInk(element: CanvasElement.Ink) {
        val alpha = if (element.tool == InkTool.HIGHLIGHTER) HIGHLIGHTER_ALPHA else 1f
        val color = parseColor(element.color)
        if (element.tool == InkTool.HIGHLIGHTER) {
            // One path, so a see-through stroke does not darken where its segments meet.
            val path = Path()
            element.points.forEachIndexed { index, point ->
                if (index == 0) {
                    path.moveTo(point.x, point.y)
                } else {
                    path.lineTo(point.x, point.y)
                }
            }
            drawPath(path, color, alpha, Stroke(element.strokeWidth, cap = StrokeCap.Round))
            return
        }
        element.points.zipWithNext { from, to ->
            drawLine(
                color = color,
                start = Offset(from.x, from.y),
                end = Offset(to.x, to.y),
                strokeWidth = (element.strokeWidth * (from.pressure + to.pressure) / 2).coerceAtLeast(MIN_STROKE_WIDTH),
                cap = StrokeCap.Round,
                alpha = alpha,
            )
        }
    }

    private fun DrawScope.drawShape(element: CanvasElement.Shape) {
        val bounds = Size(element.width, element.height)
        val color = parseColor(element.color)
        val outline = Stroke(element.strokeWidth, cap = StrokeCap.Round)
        val fill = element.fillColor?.let(::parseColor)
        val middle = element.height / 2
        val end = Offset(element.width, middle)
        when (element.shapeKind) {
            ShapeKind.RECTANGLE -> {
                val corner = CornerRadius(SHAPE_CORNER)
                fill?.let { drawRoundRect(it, size = bounds, cornerRadius = corner, style = Fill) }
                drawRoundRect(color, size = bounds, cornerRadius = corner, style = outline)
            }

            ShapeKind.CIRCLE -> {
                fill?.let { drawOval(it, size = bounds, style = Fill) }
                drawOval(color, size = bounds, style = outline)
            }

            ShapeKind.LINE -> {
                drawLine(color, Offset(0f, middle), end, element.strokeWidth, StrokeCap.Round)
            }

            ShapeKind.ARROW -> {
                drawLine(color, Offset(0f, middle), end, element.strokeWidth, StrokeCap.Round)
                val head = element.strokeWidth * ARROW_HEAD_SCALE
                for (side in listOf(-ARROW_HEAD_ANGLE, ARROW_HEAD_ANGLE)) {
                    val barb = Offset(end.x - head * cos(side), end.y - head * sin(side))
                    drawLine(color, end, barb, element.strokeWidth, StrokeCap.Round)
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

    private val Size.isUsable: Boolean
        get() = this != Size.Unspecified && width.isFinite() && height.isFinite() && width > 0 && height > 0

    private companion object {
        val UnitDensity = Density(density = 1f, fontScale = 1f)
        const val MIN_STROKE_WIDTH = 0.5f
        const val HIGHLIGHTER_ALPHA = 0.4f
        const val SHAPE_CORNER = 4f
        const val ARROW_HEAD_SCALE = 5f
        const val ARROW_HEAD_ANGLE = 0.5f
        const val PAPER_CORNER = 2f
        const val SHADOW_STEPS = 3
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

private const val STICKER_SIZE = 80f
private const val MIN_INK_BOUNDS = 20f

/** Line height as a share of the font size. */
internal const val LINE_HEIGHT = 1.15f

/**
 * Colors that are part of a finished piece rather than of the app around it. They never follow the theme: a
 * postcard made at night has to look the same in the morning and on someone else's phone.
 */
internal object CanvasPaint {
    val paper = Color.White
    val onPaper = Color(0xFF2E2B28)
    val shade = Color.Black.copy(alpha = 0.6f)
    val onShade = Color.White
    val shadow = Color.Black.copy(alpha = 0.05f)
    val missing = Color(0xFFD5D2CD)

    /** Caption size on a photo that runs across slides follows one slide, not the whole width. */
    const val WIDEST_CAPTION = 0.8f
}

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
