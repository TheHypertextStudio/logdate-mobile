package app.logdate.feature.print.book

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BookMakerTest {
    private val start = LocalDate(2026, 1, 1)

    @Test
    fun theFirstPageHasTheTitle() =
        runTest {
            val book = BookMaker().make("Lake house", listOf(photo(0)), isPicked = false)

            assertEquals("Lake house", book.title)
            assertEquals("Lake house", assertIs<BookItem.Words>(book.items.first()).heading)
        }

    @Test
    fun aJournalKeepsItsOrderAndSaysWhatDidNotFit() =
        runTest {
            val book = BookMaker(maxPages = 11).make("Lake house", List(30) { photo(it) }, isPicked = false)

            val shown = book.pictures.map { it.uri }
            assertEquals(List(shown.size) { "photo-$it" }, shown)
            assertEquals(30 - shown.size, book.leftOut)
            assertTrue(book.items.sumOf { if (it.isWide) 2 else 1 } <= 11)
        }

    @Test
    fun aYearIsPickedFromStartToEnd() =
        runTest {
            val book = BookMaker().make("2026", List(400) { photo(it, day = it * 360 / 400) }, isPicked = true)

            assertEquals(40, book.pictures.size)
            assertEquals("photo-0", book.pictures.first().uri)
            assertEquals("photo-390", book.pictures.last().uri)
            assertEquals(0, book.leftOut)
            assertTrue(book.pages.size <= BookDraft.MAX_PAGES)
        }

    @Test
    fun aYearHasAFewWordsFromEachMonth() =
        runTest {
            val words = List(60) { BookEntry.Words(start + DatePeriod(days = it), "Day $it", "x".repeat(it + 1)) }
            val book = BookMaker().make("2026", words, isPicked = true)

            assertEquals(listOf("Day 30", "Day 58", "Day 59"), book.items.drop(1).map { (it as BookItem.Words).heading })
        }

    @Test
    fun widePicturesRunAcrossTwoPagesNowAndThen() =
        runTest {
            val asked = mutableListOf<String>()
            val maker =
                BookMaker {
                    asked += it
                    1.5f
                }
            val styles = maker.make("2026", List(12) { photo(it) }, isPicked = false).pictures.map { it.style }

            assertEquals(PageStyle.TwoPages, styles.first())
            assertEquals(2, styles.count { it == PageStyle.TwoPages })
            assertTrue(PageStyle.Framed in styles, "Not every page looks the same")
            assertEquals(2, asked.size, "Only the files of pictures that could be wide are opened")
        }

    @Test
    fun uprightPicturesStayOnOnePage() =
        runTest {
            val book = BookMaker { 0.75f }.make("2026", List(12) { photo(it) }, isPicked = false)

            assertTrue(book.pictures.none { it.style == PageStyle.TwoPages })
        }

    @Test
    fun aPrintStaysAPrint() =
        runTest {
            val book = BookMaker { 2f }.make("2026", listOf(photo(0).copy(isFramed = true)), isPicked = false)

            assertEquals(PageStyle.Framed, book.pictures.single().style)
        }

    @Test
    fun aLongTextGoesOnOverSeveralPages() =
        runTest {
            val text = "We walked around the lake. ".repeat(40).trim()
            val pages =
                BookMaker()
                    .make("2026", listOf(BookEntry.Words(start, "Jan 1", text)), isPicked = false)
                    .items
                    .drop(1)
                    .map { it as BookItem.Words }

            assertEquals(listOf("Jan 1", "", ""), pages.map { it.heading })
            assertEquals(text, pages.joinToString(" ") { it.text })
            assertTrue(pages.all { it.text.length <= BookDraft.TEXT_MAX && it.text.endsWith(".") })
        }

    @Test
    fun textWithoutSpacesNeverSplitsACharacter() {
        val parts = "a${"😀".repeat(300)}".inPageLengths(max = 100)

        assertEquals("a${"😀".repeat(300)}", parts.joinToString(""))
        assertTrue(parts.none { it.last().isHighSurrogate() })
    }

    private fun photo(
        index: Int,
        day: Int = index,
    ) = BookEntry.Picture(start + DatePeriod(days = day), "photo-$index")
}
