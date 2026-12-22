package app.logdate.feature.print.product

/** A rectangle on a printed page, in inches from the page's top left corner. */
data class PrintArea(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height

    /** The same rectangle with [inches] taken off every side. */
    fun inset(inches: Float): PrintArea = PrintArea(left + inches, top + inches, width - inches * 2, height - inches * 2)
}

/**
 * Something a printer can make, described by the pages it needs. Sizes are in inches, the unit
 * printers quote.
 *
 * A page is the finished piece plus [bleed] on every side. Bleed is printed and then cut off, so a
 * picture that reaches the edge has no white sliver where the cut lands slightly out.
 *
 * @property id Name used in orders and file names.
 * @property trimWidth Width of the finished piece, after cutting.
 * @property trimHeight Height of the finished piece, after cutting.
 * @property safeMargin How far inside the cut anything that must not be cut off has to stay.
 * @property pageCount How many pages the print file has.
 * @property addressArea The part of the last page the printer fills with the address and postage,
 *   which has to be left blank. Null for something that is not mailed as it is.
 */
data class PrintProduct(
    val id: String,
    val trimWidth: Float,
    val trimHeight: Float,
    val bleed: Float,
    val safeMargin: Float,
    val pageCount: Int,
    val addressArea: PrintArea?,
    val dotsPerInch: Int = 300,
) {
    /** The whole page, bleed included. */
    val page: PrintArea = PrintArea(0f, 0f, trimWidth + bleed * 2, trimHeight + bleed * 2)

    /** What is left after cutting. */
    val trim: PrintArea = page.inset(bleed)

    /** Where anything that must survive the cut belongs. */
    val safe: PrintArea = trim.inset(safeMargin)

    val pageWidthPx: Int = (page.width * dotsPerInch).toInt()
    val pageHeightPx: Int = (page.height * dotsPerInch).toInt()
}

/** The products LogDate knows how to lay out. */
object PrintProducts {
    /** A 6 by 4 inch card: a picture on the front, a message and an address on the back. */
    val Postcard =
        PrintProduct(
            id = "postcard-6x4",
            trimWidth = 6f,
            trimHeight = 4f,
            bleed = 0.125f,
            safeMargin = 0.25f,
            pageCount = 2,
            // 3.2835 by 2.375 inches, 0.275 from the right edge of the page and 0.25 from the bottom.
            addressArea = PrintArea(left = 2.6915f, top = 1.625f, width = 3.2835f, height = 2.375f),
        )

    /** [count] sheets of 5.83 by 8.25 inches. Nothing is printed up to the edge, so there is no bleed. */
    fun stickerSheets(count: Int) =
        PrintProduct(
            id = "sticker-sheet-6x8",
            trimWidth = 5.83f,
            trimHeight = 8.25f,
            bleed = 0f,
            safeMargin = 0.25f,
            pageCount = count,
            addressArea = null,
        )

    /** The fewest pages a hardcover can be bound with. */
    const val BOOK_MIN_PAGES = 24

    /**
     * A square hardcover with [pages] pages. Its print file starts with the front cover.
     *
     * It is printed at 200 dots per inch, the least that looks sharp in a book, so a phone can make the file
     * for a long one.
     */
    fun photoBook(pages: Int) =
        PrintProduct(
            id = "photo-book-8.5x8.5",
            trimWidth = 8.5f,
            trimHeight = 8.5f,
            bleed = 0.125f,
            safeMargin = 0.5f,
            pageCount = pages + 1,
            addressArea = null,
            dotsPerInch = 200,
        )
}
