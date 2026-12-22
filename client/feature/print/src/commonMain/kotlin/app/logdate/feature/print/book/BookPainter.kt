package app.logdate.feature.print.book

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.logdate.feature.print.card.FIT_CHECK_SCALE
import app.logdate.feature.print.card.FrontStyle
import app.logdate.feature.print.card.PhotoPlacement
import app.logdate.feature.print.card.PrintedWords
import app.logdate.feature.print.card.drawCaptionShade
import app.logdate.feature.print.card.drawPhoto
import app.logdate.feature.print.card.rect
import app.logdate.feature.print.card.rememberPrintedWords
import app.logdate.feature.print.card.size
import app.logdate.feature.print.product.PrintArea
import app.logdate.feature.print.product.PrintProducts
import app.logdate.ui.theme.PrintedColors

/**
 * Draws the cover and the pages of a book the same way on the screen and into the print file.
 *
 * Every page is drawn whole, bleed included, from the top left corner. Places are in inches, and scale is how many
 * pixels an inch takes.
 */
internal class BookPainter(
    private val words: PrintedWords,
) {
    private val product = PrintProducts.photoBook(PrintProducts.BOOK_MIN_PAGES)

    fun DrawScope.drawCover(
        book: BookDraft,
        photo: Painter?,
        scale: Float,
    ) {
        val hasPhoto = book.cover.uri != null
        drawPicture(photo, hasPhoto, book.title, isFramed = book.cover.style == FrontStyle.Framed, isCover = true, half = null, scale)
    }

    /** @param photo the picture on [page], or null while it loads and when there is none */
    fun DrawScope.drawPage(
        page: BookPage?,
        photo: Painter?,
        scale: Float,
    ) {
        when (val item = page?.item) {
            is BookItem.Picture -> {
                drawPicture(photo, hasPhoto = true, item.caption, item.style == PageStyle.Framed, isCover = false, page.half, scale)
            }

            is BookItem.Words -> {
                drawRect(PrintedColors.paper, size = product.page.size(scale))
                drawWords(item, scale)
            }

            null -> {
                drawRect(PrintedColors.paper, size = product.page.size(scale))
            }
        }
    }

    private fun DrawScope.drawPicture(
        photo: Painter?,
        hasPhoto: Boolean,
        caption: String,
        isFramed: Boolean,
        isCover: Boolean,
        half: PageHalf?,
        scale: Float,
    ) {
        val page = product.page
        val trim = product.trim
        drawRect(PrintedColors.paper, size = page.size(scale))
        val isOnPaper = isFramed || !hasPhoto
        // A picture across two pages has its caption on the first one.
        val hasCaption = caption.isNotBlank() && half != PageHalf.Right
        if (hasPhoto) {
            val frame = if (isFramed) framed(trim, hasCaption || isCover) else page
            // Across two pages the picture fills both, and each page shows its half of it.
            val whole =
                when (half) {
                    PageHalf.Left -> PrintArea(0f, 0f, trim.width * 2 + product.bleed * 2, page.height)
                    PageHalf.Right -> PrintArea(-trim.width, 0f, trim.width * 2 + product.bleed * 2, page.height)
                    null -> frame
                }
            drawPhoto(photo, frame.rect(scale)) { PhotoPlacement().pictureArea(whole, it).rect(scale) }
        }
        if (!hasCaption) return
        val size =
            when {
                isCover -> COVER_TITLE_SIZE
                isOnPaper -> CAPTION_ON_PAPER_SIZE
                else -> CAPTION_ON_PHOTO_SIZE
            }
        val area = trim.inset(CAPTION_INSET)
        val text =
            words.measure(
                caption.trim(),
                size.sp,
                if (isOnPaper) PrintedColors.ink else PrintedColors.onShade,
                area,
                scale,
                maxLines = 2,
                weight = if (isCover) FontWeight.Medium else null,
            )
        val top =
            if (isOnPaper) {
                (trim.bottom - CAPTION_BAND / 2) * scale - text.size.height / 2
            } else {
                area.bottom * scale - text.size.height
            }
        if (!isOnPaper) drawCaptionShade(top - SHADE_ABOVE_CAPTION * scale, page.size(scale))
        drawText(text, topLeft = Offset(area.left * scale, top))
    }

    private fun framed(
        trim: PrintArea,
        hasCaption: Boolean,
    ) = PrintArea(
        trim.left + FRAME,
        trim.top + FRAME,
        trim.width - FRAME * 2,
        trim.height - FRAME - if (hasCaption) CAPTION_BAND else FRAME,
    )

    private fun DrawScope.drawWords(
        item: BookItem.Words,
        scale: Float,
    ) {
        val area = product.trim.inset(WORDS_INSET)
        val size =
            TEXT_SIZES.firstOrNull { size ->
                val (heading, text) = measureWords(item, size, area, FIT_CHECK_SCALE)
                val gap = if (heading != null && text != null) HEADING_GAP * FIT_CHECK_SCALE else 0f
                (heading?.size?.height ?: 0) + gap + (text?.size?.height ?: 0) <= area.height * FIT_CHECK_SCALE
            } ?: TEXT_SIZES.last()
        val (heading, text) = measureWords(item, size, area, scale)
        val gap = if (heading != null && text != null) HEADING_GAP * scale else 0f
        val height = (heading?.size?.height ?: 0) + gap + (text?.size?.height ?: 0)
        // A few words start a third of the way down, where a page is looked at first.
        val top = (area.top * scale).coerceAtLeast(minOf(WORDS_TOP * scale, area.bottom * scale - height))
        if (heading != null) drawText(heading, topLeft = Offset(area.left * scale, top))
        if (text != null) drawText(text, topLeft = Offset(area.left * scale, top + (heading?.size?.height ?: 0) + gap))
    }

    private fun measureWords(
        item: BookItem.Words,
        size: Int,
        area: PrintArea,
        scale: Float,
    ): Pair<TextLayoutResult?, TextLayoutResult?> {
        val heading =
            item.heading.trim().takeIf { it.isNotEmpty() }?.let {
                words.measure(it, HEADING_SIZE.sp, PrintedColors.ink, area, scale, maxLines = 2, weight = FontWeight.Medium)
            }
        val text =
            item.text
                .trim()
                .takeIf { it.isNotEmpty() }
                ?.let { words.measure(it, size.sp, PrintedColors.ink, area, scale) }
        return heading to text
    }

    private companion object {
        const val FRAME = 0.75f
        const val CAPTION_BAND = 1.7f
        const val CAPTION_INSET = 0.75f
        const val SHADE_ABOVE_CAPTION = 1f
        const val COVER_TITLE_SIZE = 34
        const val CAPTION_ON_PHOTO_SIZE = 24
        const val CAPTION_ON_PAPER_SIZE = 22
        const val WORDS_INSET = 1f
        const val WORDS_TOP = 2.9f
        const val HEADING_SIZE = 30
        const val HEADING_GAP = 0.25f
        val TEXT_SIZES = listOf(24, 21, 18, 16, 14)
    }
}

/** @param isForFile whether it draws print files */
@Composable
internal fun rememberBookPainter(
    textStyle: TextStyle,
    isForFile: Boolean = false,
): BookPainter {
    val words = rememberPrintedWords(textStyle, isForFile)
    return remember(words) { BookPainter(words) }
}
