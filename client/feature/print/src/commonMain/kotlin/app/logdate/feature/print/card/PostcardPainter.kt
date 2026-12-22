package app.logdate.feature.print.card

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.logdate.feature.print.product.PrintArea
import app.logdate.ui.theme.PrintedColors
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.caveat_regular
import org.jetbrains.compose.resources.Font
import kotlin.math.roundToInt

/** What the printer adds to the back itself. Shown in a preview and never part of the print file. */
data class PrinterMarks(
    val addressLines: List<String>,
    val postage: String,
)

/**
 * Draws a card the same way on the screen and into the print file, so what someone approves is what
 * gets printed. Everything is placed in inches, and [scale] below is how many pixels an inch takes.
 *
 * @param textStyle the app's text style. Its size and color are replaced with printed ones.
 * @param handwriting the font a handwritten message is set in.
 */
class PostcardPainter(
    private val textMeasurer: TextMeasurer,
    private val textStyle: TextStyle,
    private val handwriting: FontFamily,
) {
    /** Draws the whole front page, bleed included, from the top left corner of this scope. */
    fun DrawScope.drawFront(
        draft: PostcardDraft,
        photo: Painter?,
        layout: FrontLayout,
        scale: Float,
    ) {
        drawRect(PrintedColors.paper, size = layout.page.size(scale))
        val frame = layout.photo.rect(scale)
        if (photo == null) {
            drawRect(PrintedColors.faintInk, frame.topLeft, frame.size)
        } else {
            val picture = draft.pictureArea(layout, photo.aspectRatio).rect(scale)
            clipRect(frame.left, frame.top, frame.right, frame.bottom) {
                translate(picture.left, picture.top) {
                    with(photo) { draw(picture.size) }
                }
            }
        }
        if (draft.caption.isNotBlank() && !draft.isFinished) drawCaption(draft.caption.trim(), draft.style, layout, scale)
    }

    /** A finished card is shown whole, with paper around it when it has another shape than the card. */
    private fun PostcardDraft.pictureArea(
        layout: FrontLayout,
        aspectRatio: Float,
    ): PrintArea {
        val filled = placement.pictureArea(layout.photo, aspectRatio)
        val cut = filled.width / layout.photo.width * filled.height / layout.photo.height
        if (!isFinished || cut <= SAME_SHAPE) return filled
        val width = minOf(layout.trim.width, layout.trim.height * aspectRatio)
        val height = width / aspectRatio
        return PrintArea((layout.page.width - width) / 2, (layout.page.height - height) / 2, width, height)
    }

    private fun DrawScope.drawCaption(
        caption: String,
        style: FrontStyle,
        layout: FrontLayout,
        scale: Float,
    ) {
        val isOverPhoto = style == FrontStyle.EdgeToEdge
        val text =
            measure(
                text = caption,
                fontSize = if (isOverPhoto) 14.sp else 11.sp,
                color = if (isOverPhoto) PrintedColors.onShade else PrintedColors.ink,
                area = layout.caption,
                scale = scale,
                maxLines = if (isOverPhoto) 2 else 1,
                align = if (isOverPhoto) TextAlign.Start else TextAlign.Center,
            )
        val area = layout.caption.rect(scale)
        val top = area.bottom - text.size.height
        if (isOverPhoto) {
            val shadeTop = top - SHADE_ABOVE_CAPTION * scale
            drawRect(
                brush = Brush.verticalGradient(listOf(Color.Transparent, PrintedColors.shade), shadeTop, layout.page.bottom * scale),
                topLeft = Offset(0f, shadeTop),
                size = Size(layout.page.width * scale, layout.page.bottom * scale - shadeTop),
            )
        }
        drawText(text, topLeft = Offset(area.left, top))
    }

    /** Draws the whole back page, bleed included. [marks] is null in a print file. */
    fun DrawScope.drawBack(
        message: String,
        style: MessageStyle,
        marks: PrinterMarks?,
        layout: BackLayout,
        scale: Float,
    ) {
        drawRect(PrintedColors.paper, size = layout.page.size(scale))
        val area = layout.message.rect(scale)
        clipRect(area.left, area.top, area.right, area.bottom) {
            drawText(measureMessage(message, style, layout.message, scale).text, topLeft = area.topLeft)
        }
        if (marks != null) drawMarks(marks, layout, scale)
    }

    private fun DrawScope.drawMarks(
        marks: PrinterMarks,
        layout: BackLayout,
        scale: Float,
    ) {
        val dividerX = (layout.message.right + layout.address.left) / 2 * scale
        drawLine(
            PrintedColors.faintInk,
            Offset(dividerX, layout.message.top * scale),
            Offset(dividerX, layout.message.bottom * scale),
            strokeWidth = LINE_WIDTH * scale,
        )
        val stamp = PrintArea(layout.address.right - STAMP_WIDTH, layout.message.top, STAMP_WIDTH, STAMP_HEIGHT)
        drawRect(PrintedColors.faintInk, stamp.rect(scale).topLeft, stamp.size(scale), style = Stroke(LINE_WIDTH * scale))
        val postage = measure(marks.postage, 7.sp, PrintedColors.faintInk, stamp.inset(STAMP_PADDING), scale, 2, TextAlign.Center)
        drawText(
            postage,
            topLeft =
                Offset(
                    (stamp.left + STAMP_PADDING) * scale,
                    (stamp.top + stamp.height / 2) * scale - postage.size.height / 2,
                ),
        )
        val lines = layout.address.inset(ADDRESS_PADDING)
        val address = measure(marks.addressLines.joinToString("\n"), 11.sp, PrintedColors.ink, lines, scale, ADDRESS_MAX_LINES)
        drawText(address, topLeft = Offset(lines.left * scale, (lines.top + lines.height / 2) * scale - address.size.height / 2))
    }

    /** Whether all of [message] can be read on the card at the smallest size it is printed in. */
    fun fits(
        message: String,
        style: MessageStyle,
        layout: BackLayout = BackLayout.of(),
    ): Boolean = measureMessage(message, style, layout.message, FIT_CHECK_SCALE).fits

    /** The message at the largest size that fits, or at the smallest size when none does. */
    private fun measureMessage(
        message: String,
        style: MessageStyle,
        area: PrintArea,
        scale: Float,
    ): FittedMessage {
        val font = if (style == MessageStyle.Handwritten) handwriting else null

        fun at(
            size: Int,
            scale: Float,
        ) = measure(message, size.sp, PrintedColors.ink, area, scale, font = font)

        // The size is chosen at one scale, so the screen and the print file always agree on it.
        val sizes = if (font != null) HANDWRITING_SIZES else MESSAGE_SIZES
        val size = sizes.firstOrNull { at(it, FIT_CHECK_SCALE).size.height <= area.height * FIT_CHECK_SCALE }
        return FittedMessage(at(size ?: sizes.last(), scale), fits = size != null)
    }

    private fun measure(
        text: String,
        fontSize: TextUnit,
        color: Color,
        area: PrintArea,
        scale: Float,
        maxLines: Int = Int.MAX_VALUE,
        align: TextAlign = TextAlign.Start,
        font: FontFamily? = null,
    ): TextLayoutResult {
        val width = (area.width * scale).roundToInt().coerceAtLeast(1)
        return textMeasurer.measure(
            text = text,
            style =
                textStyle.copy(
                    color = color,
                    fontSize = fontSize,
                    lineHeight = fontSize * LINE_SPACING,
                    letterSpacing = 0.sp,
                    textAlign = align,
                    // A card reads the way it is written, whichever way the app runs.
                    textDirection = TextDirection.Content,
                    fontFamily = font ?: textStyle.fontFamily,
                ),
            overflow = TextOverflow.Ellipsis,
            maxLines = maxLines,
            constraints = Constraints(minWidth = width, maxWidth = width),
            // One point is 1/72 of an inch, and the reader's text size setting doesn't change a printed card.
            density = Density(density = scale / POINTS_PER_INCH, fontScale = 1f),
        )
    }

    private class FittedMessage(
        val text: TextLayoutResult,
        val fits: Boolean,
    )

    private companion object {
        val MESSAGE_SIZES = listOf(12, 11, 10, 9)

        /** Handwriting is drawn smaller than type of the same size, so it is set larger. */
        val HANDWRITING_SIZES = listOf(17, 16, 15, 14, 13, 12)
        const val LINE_SPACING = 1.35f
        const val POINTS_PER_INCH = 72f
        const val FIT_CHECK_SCALE = 300f
        const val LINE_WIDTH = 0.01f
        const val STAMP_WIDTH = 0.75f
        const val STAMP_HEIGHT = 0.9f
        const val STAMP_PADDING = 0.06f
        const val ADDRESS_PADDING = 0.3f
        const val ADDRESS_MAX_LINES = 7
        const val SHADE_ABOVE_CAPTION = 0.6f

        /** A picture that loses less than this much of itself fills the card. */
        const val SAME_SHAPE = 1.06f
    }
}

/**
 * Remembers a painter that sets words in [textStyle].
 *
 * @param isForFile whether it draws print files. Those are drawn away from the main thread, where a
 *   text measurer that caches can't be shared, so it gets one without a cache.
 */
@Composable
fun rememberPostcardPainter(
    textStyle: TextStyle,
    isForFile: Boolean = false,
): PostcardPainter {
    val measurer = rememberTextMeasurer(cacheSize = if (isForFile) 0 else 8)
    val handwriting = FontFamily(Font(Res.font.caveat_regular))
    return remember(measurer, textStyle, handwriting) { PostcardPainter(measurer, textStyle, handwriting) }
}

/** Width divided by height, or square for a picture that doesn't say. */
internal val Painter.aspectRatio: Float
    get() = intrinsicSize.let { if (it.width > 0f && it.height > 0f) it.width / it.height else 1f }

private fun PrintArea.rect(scale: Float): Rect = Rect(left * scale, top * scale, right * scale, bottom * scale)

private fun PrintArea.size(scale: Float): Size = Size(width * scale, height * scale)
