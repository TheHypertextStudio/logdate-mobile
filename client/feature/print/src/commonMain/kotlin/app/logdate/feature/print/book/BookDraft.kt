package app.logdate.feature.print.book

import app.logdate.feature.print.card.FrontStyle
import app.logdate.feature.print.product.PrintProducts
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** How a picture sits in a book: on one page, with or without a paper border, or across two. */
@Serializable
enum class PageStyle { EdgeToEdge, Framed, TwoPages }

/** Something with a page of its own. */
@Serializable
sealed interface BookItem {
    /** Tells apart two that are otherwise the same. */
    val id: Int

    /** @property altText What it shows, for people who can't see it. It is never printed. */
    @Serializable
    @SerialName("picture")
    data class Picture(
        override val id: Int,
        val uri: String,
        val caption: String = "",
        val altText: String = "",
        val style: PageStyle = PageStyle.EdgeToEdge,
    ) : BookItem

    @Serializable
    @SerialName("words")
    data class Words(
        override val id: Int,
        val heading: String = "",
        val text: String = "",
    ) : BookItem
}

/**
 * The outside of a book.
 *
 * @property uri The picture on it, or null for a plain one.
 */
@Serializable
data class BookCover(
    val uri: String? = null,
    val style: FrontStyle = FrontStyle.EdgeToEdge,
)

/** Which half of a picture that runs across two pages is on one of them. */
enum class PageHalf { Left, Right }

/**
 * One side of a sheet in a book.
 *
 * @property item What is on it, or null when it is blank.
 * @property half Set when [item] runs on to the page next to it.
 */
data class BookPage(
    val item: BookItem? = null,
    val half: PageHalf? = null,
)

/**
 * Two pages that lie open next to each other.
 *
 * @property left Null inside the front cover.
 * @property right Null inside the back cover.
 */
data class BookSpread(
    val left: BookPage?,
    val right: BookPage?,
)

/**
 * Everything someone decides about a book before ordering it.
 *
 * @property source What it was made from, as [BookSource.id]. Empty before anything is chosen.
 * @property items What is in it, in order.
 * @property leftOut How many entries didn't fit.
 */
@Serializable
data class BookDraft(
    val source: String = "",
    val title: String = "",
    val cover: BookCover = BookCover(),
    val items: List<BookItem> = emptyList(),
    val leftOut: Int = 0,
) {
    /** Every page, from the first right-hand one. A book has as many blank ones as its printer needs. */
    @Transient
    val pages: List<BookPage> = if (items.isEmpty()) emptyList() else layOut(items)

    /** What is seen as the book is turned, from the first page alone to the last page alone. */
    @Transient
    val spreads: List<BookSpread> =
        if (pages.isEmpty()) emptyList() else (0..pages.size / 2).map { BookSpread(pages.getOrNull(it * 2 - 1), pages.getOrNull(it * 2)) }

    /** How many pages at the end are there only because a book can't be any thinner. */
    val blankAtEnd: Int get() = pages.takeLastWhile { it.item == null }.size

    /** Every picture in it, once each. */
    val pictures: List<BookItem.Picture> get() = items.filterIsInstance<BookItem.Picture>().distinctBy { it.uri }

    fun item(id: Int?): BookItem? = items.find { it.id == id }

    /** The number of the first spread that shows the item called [id], or null when it isn't in the book. */
    fun spreadOf(id: Int): Int? = pages.indexOfFirst { it.item?.id == id }.takeIf { it >= 0 }?.let { (it + 1) / 2 }

    fun change(
        id: Int,
        change: (BookItem) -> BookItem,
    ): BookDraft = copy(items = items.map { if (it.id == id) change(it) else it })

    fun remove(id: Int): BookDraft = copy(items = items.filter { it.id != id })

    companion object {
        /** Keeps the print file small enough for a phone to make. */
        const val MAX_PAGES = 80
        const val TITLE_MAX = 40
        const val HEADING_MAX = 40

        /** What fits on a page at the smallest size it is printed in. */
        const val TEXT_MAX = 450
    }
}

/**
 * Puts [items] on pages in order.
 *
 * A picture across two pages has to start on a left one. When the next page is a right one, the next single page
 * moves up to fill it, and when there is none it stays blank.
 */
private fun layOut(items: List<BookItem>): List<BookPage> {
    val waiting = items.toMutableList()
    val pages = mutableListOf<BookPage>()
    while (waiting.isNotEmpty()) {
        val isLeft = pages.size % 2 == 1
        val next = if (isLeft || !waiting.first().isWide) 0 else waiting.indexOfFirst { !it.isWide }
        if (next < 0) {
            pages += BookPage()
            continue
        }
        val item = waiting.removeAt(next)
        if (item.isWide) {
            pages += BookPage(item, PageHalf.Left)
            pages += BookPage(item, PageHalf.Right)
        } else {
            pages += BookPage(item)
        }
    }
    while (pages.size < PrintProducts.BOOK_MIN_PAGES || pages.size % 2 == 1) pages += BookPage()
    return pages
}

internal val BookItem.isWide: Boolean get() = this is BookItem.Picture && style == PageStyle.TwoPages
