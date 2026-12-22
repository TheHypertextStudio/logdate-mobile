package app.logdate.feature.print.book

import kotlinx.datetime.LocalDate

/** Something from a journal that can go in a book. */
internal sealed interface BookEntry {
    val day: LocalDate

    data class Picture(
        override val day: LocalDate,
        val uri: String,
        val caption: String = "",
        val altText: String = "",
        val isFramed: Boolean = false,
    ) : BookEntry

    data class Words(
        override val day: LocalDate,
        val heading: String,
        val text: String,
    ) : BookEntry
}

/**
 * Makes the first version of a book, for someone to change.
 *
 * Entries stay in the order they are given. Now and then a wide picture runs across two pages, and in between some
 * have a paper border, so no two openings in a row look the same.
 *
 * @param aspectRatio finds a picture's width divided by its height, or null when that isn't known. It has to open the
 *   picture's file, so it is only asked about those that could run across two pages.
 */
internal class BookMaker(
    private val maxPages: Int = BookDraft.MAX_PAGES,
    private val aspectRatio: suspend (uri: String) -> Float? = { null },
) {
    /** @param isPicked whether to pick from [entries], evenly, instead of stopping when the book is full */
    suspend fun make(
        title: String,
        entries: List<BookEntry>,
        isPicked: Boolean,
    ): BookDraft {
        // The first page only has the title.
        val room = maxPages - 1
        val chosen = if (isPicked) entries.pick() else entries
        val items = mutableListOf<BookItem>(BookItem.Words(id = 0, heading = title.take(BookDraft.HEADING_MAX)))
        var pagesUsed = 0
        var pagesSinceWide = WIDE_EVERY
        var plainInARow = 0
        var placed = 0
        for (entry in chosen) {
            val new = entry.items(firstId = items.size, mayBeWide = pagesSinceWide >= WIDE_EVERY, mayBePlain = plainInARow < PLAIN_IN_A_ROW)
            val pages = new.sumOf { if (it.isWide) 2 else 1 }
            if (pagesUsed + pages > room) break
            items += new
            pagesUsed += pages
            placed++
            pagesSinceWide = if (new.any { it.isWide }) 0 else pagesSinceWide + pages
            plainInARow = if ((new.last() as? BookItem.Picture)?.style == PageStyle.EdgeToEdge) plainInARow + 1 else 0
        }
        return BookDraft(title = title.take(BookDraft.TITLE_MAX), items = items, leftOut = if (isPicked) 0 else chosen.size - placed)
    }

    /** Pictures from the whole time in even steps, and with each month's first ones a few words from that month. */
    private fun List<BookEntry>.pick(): List<BookEntry> {
        val pictures = filterIsInstance<BookEntry.Picture>().inEvenSteps(PICTURES_PICKED).toSet()
        val words =
            filterIsInstance<BookEntry.Words>()
                .groupBy { it.day.year to it.day.month }
                .mapNotNull { (_, ofMonth) -> ofMonth.filter { it.text.length <= SHORT_TEXT }.maxByOrNull { it.text.length } }
                .toSet()
        return filter { it in pictures || it in words }
    }

    private fun <T> List<T>.inEvenSteps(count: Int): List<T> = if (size <= count) this else List(count) { this[it * size / count] }

    private suspend fun BookEntry.items(
        firstId: Int,
        mayBeWide: Boolean,
        mayBePlain: Boolean,
    ): List<BookItem> =
        when (this) {
            is BookEntry.Picture -> {
                val style =
                    when {
                        isFramed -> PageStyle.Framed
                        mayBeWide && (aspectRatio(uri) ?: 1f) >= WIDE_RATIO -> PageStyle.TwoPages
                        mayBePlain -> PageStyle.EdgeToEdge
                        else -> PageStyle.Framed
                    }
                listOf(BookItem.Picture(firstId, uri, caption.trim(), altText, style))
            }

            is BookEntry.Words -> {
                text.inPageLengths().mapIndexed { index, part ->
                    BookItem.Words(firstId + index, heading = if (index == 0) heading else "", text = part)
                }
            }
        }

    private companion object {
        const val WIDE_EVERY = 5
        const val PLAIN_IN_A_ROW = 2
        const val WIDE_RATIO = 1.3f
        const val PICTURES_PICKED = 40
        const val SHORT_TEXT = 200
    }
}

/** Splits a text into parts that each fit on a page, between paragraphs, sentences or words, whichever comes first. */
internal fun String.inPageLengths(max: Int = BookDraft.TEXT_MAX): List<String> {
    val parts = mutableListOf<String>()
    var rest = trim()
    while (rest.length > max) {
        val room = rest.take(max)
        val end =
            listOf("\n", ". ", " ")
                .map { room.lastIndexOf(it) }
                .firstOrNull { it >= max / 2 }
                ?.plus(1)
                // Text without spaces is cut anywhere but inside a character that takes two places.
                ?: if (room.last().isHighSurrogate()) max - 1 else max
        parts += rest.take(end).trim()
        rest = rest.drop(end).trim()
    }
    if (rest.isNotEmpty()) parts += rest
    return parts
}
