package app.logdate.feature.print.card

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import app.logdate.feature.print.product.PrintArea
import app.logdate.ui.theme.PrintedColors
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.caveat_regular
import org.jetbrains.compose.resources.Font

/** What the printer adds to the back itself. Shown in a preview and never part of the print file. */
data class PrinterMarks(
    val addressLines: List<String>,
    val postage: String,
)

/**
 * Draws a card the same way on the screen and into the print file, so what someone approves is what
 * gets printed. Everything is placed in inches, and [scale] below is how many pixels an inch takes.
 *
 * @param handwriting the font a handwritten message is set in.
 */
class PostcardPainter(
    private val words: PrintedWords,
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
        drawPhoto(photo, frame) { draft.pictureArea(layout, it).rect(scale) }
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
            words.measure(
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
            drawCaptionShade(top - SHADE_ABOVE_CAPTION * scale, layout.page.size(scale))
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
        val postage = words.measure(marks.postage, 7.sp, PrintedColors.faintInk, stamp.inset(STAMP_PADDING), scale, 2, TextAlign.Center)
        drawText(
            postage,
            topLeft =
                Offset(
                    (stamp.left + STAMP_PADDING) * scale,
                    (stamp.top + stamp.height / 2) * scale - postage.size.height / 2,
                ),
        )
        val lines = layout.address.inset(ADDRESS_PADDING)
        val address = words.measure(marks.addressLines.joinToString("\n"), 11.sp, PrintedColors.ink, lines, scale, ADDRESS_MAX_LINES)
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
        ) = words.measure(message, size.sp, PrintedColors.ink, area, scale, font = font)

        // The size is chosen at one scale, so the screen and the print file always agree on it.
        val sizes = if (font != null) HANDWRITING_SIZES else MESSAGE_SIZES
        val size = sizes.firstOrNull { at(it, FIT_CHECK_SCALE).size.height <= area.height * FIT_CHECK_SCALE }
        return FittedMessage(at(size ?: sizes.last(), scale), fits = size != null)
    }

    private class FittedMessage(
        val text: TextLayoutResult,
        val fits: Boolean,
    )

    private companion object {
        val MESSAGE_SIZES = listOf(12, 11, 10, 9)

        /** Handwriting is drawn smaller than type of the same size, so it is set larger. */
        val HANDWRITING_SIZES = listOf(17, 16, 15, 14, 13, 12)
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
 * @param isForFile whether it draws print files
 */
@Composable
fun rememberPostcardPainter(
    textStyle: TextStyle,
    isForFile: Boolean = false,
): PostcardPainter {
    val words = rememberPrintedWords(textStyle, isForFile)
    val handwriting = FontFamily(Font(Res.font.caveat_regular))
    return remember(words, handwriting) { PostcardPainter(words, handwriting) }
}
