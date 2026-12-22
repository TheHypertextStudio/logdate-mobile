package app.logdate.feature.print.book

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BookDraftTest {
    @Test
    fun aThinBookIsFilledUpWithBlankPages() {
        val book = BookDraft(items = listOf(picture(1), picture(2)))

        assertEquals(24, book.pages.size)
        assertEquals(22, book.blankAtEnd)
    }

    @Test
    fun aBookAlwaysHasAnEvenNumberOfPages() = assertEquals(26, BookDraft(items = List(25) { picture(it) }).pages.size)

    @Test
    fun itOpensOnOnePageAndClosesOnOne() {
        val spreads = BookDraft(items = List(24) { picture(it) }).spreads

        assertEquals(13, spreads.size)
        assertNull(spreads.first().left)
        assertEquals(
            0,
            spreads
                .first()
                .right
                ?.item
                ?.id,
        )
        assertEquals(listOf(1, 2), listOf(spreads[1].left, spreads[1].right).map { it?.item?.id })
        assertEquals(
            23,
            spreads
                .last()
                .left
                ?.item
                ?.id,
        )
        assertNull(spreads.last().right)
    }

    @Test
    fun aWidePictureLiesAcrossOneOpening() {
        val book = BookDraft(items = listOf(picture(0), wide(1), picture(2)))

        val opening = book.spreads[1]
        assertEquals(BookPage(wide(1), PageHalf.Left), opening.left)
        assertEquals(BookPage(wide(1), PageHalf.Right), opening.right)
    }

    @Test
    fun theNextPageMovesUpInFrontOfAWidePicture() {
        val book = BookDraft(items = listOf(picture(0), picture(1), wide(2), wide(3), picture(4)))

        assertEquals(listOf(0, 1, 4, 2, 2, 3, 3), book.pages.take(7).map { it.item?.id })
    }

    @Test
    fun aPageStaysBlankWhenNothingCanMoveUp() {
        val book = BookDraft(items = listOf(wide(0)))

        assertEquals(listOf(null, 0, 0), book.pages.take(3).map { it.item?.id })
        assertEquals(1, book.spreadOf(0))
        assertEquals(21, book.blankAtEnd)
    }

    private fun picture(id: Int) = BookItem.Picture(id, "photo-$id")

    private fun wide(id: Int) = BookItem.Picture(id, "photo-$id", style = PageStyle.TwoPages)
}
