package app.logdate.feature.print.book

import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.feature.print.card.PrintPage
import app.logdate.feature.print.card.drawPage
import app.logdate.feature.print.card.printPdf
import app.logdate.feature.print.product.PrintProducts

/**
 * Draws [book] into a PDF: the front cover, and then every page in order.
 *
 * Only one picture is in memory at a time. Returns null when a picture can't be read, because a book with a hole
 * in it must not be printed.
 *
 * @param loadPhoto reads the picture with a uri, in a form that can be drawn into a file
 */
internal suspend fun bookFile(
    book: BookDraft,
    painter: BookPainter,
    loadPhoto: suspend (String) -> Painter?,
): ByteArray? {
    if (book.pages.isEmpty()) return null
    val product = PrintProducts.photoBook(book.pages.size)
    val scale = product.dotsPerInch.toFloat()
    val cover = book.cover.uri?.let { loadPhoto(it) ?: return null }
    val pages =
        mutableListOf<PrintPage>(
            product.drawPage(LayoutDirection.Ltr) { with(painter) { drawCover(book, cover, scale) } },
        )
    var uri: String? = null
    var photo: Painter? = null
    for (page in book.pages) {
        val wanted = (page.item as? BookItem.Picture)?.uri
        // Both halves of a picture across two pages come one after the other.
        if (wanted != uri) photo = wanted?.let { loadPhoto(it) ?: return null }
        uri = wanted
        pages += product.drawPage(LayoutDirection.Ltr) { with(painter) { drawPage(page, photo, scale) } }
    }
    return printPdf(product, pages)
}
