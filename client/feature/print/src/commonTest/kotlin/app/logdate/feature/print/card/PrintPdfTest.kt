package app.logdate.feature.print.card

import app.logdate.feature.print.product.PrintProducts
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class PrintPdfTest {
    private val pages = List(2) { PrintPage(byteArrayOf(1, 2, 3, it.toByte()), 1875, 1275) }
    private val file = printPdf(PrintProducts.Postcard, pages)
    private val text = file.decodeToString()

    @Test
    fun pagesAreTheRealSizeOfTheCardWithTheCutMarked() {
        assertContains(text, "/Count 2")
        assertContains(text, "/MediaBox [0 0 450 306]")
        assertContains(text, "/TrimBox [9 9 441 297]")
    }

    @Test
    fun everyObjectIsWhereTheTableSaysItIs() {
        val offsets = Regex("""(\d{10}) 00000 n""").findAll(text.substringAfter("xref\n")).map { it.groupValues[1].toInt() }.toList()

        assertEquals(8, offsets.size)
        offsets.forEachIndexed { index, offset ->
            val start = "${index + 1} 0 obj"
            assertEquals(start, file.copyOfRange(offset, offset + start.length).decodeToString())
        }
    }

    @Test
    fun cutsInsideAPageHaveAnInkOfTheirOwnMeasuredFromTheBottom() {
        val square = floatArrayOf(1f, 1f, 2f, 1f, 2f, 2f, 1f, 2f)
        val sheet = printPdf(PrintProducts.stickerSheets(1), listOf(PrintPage(byteArrayOf(1), 1749, 2475, listOf(square)))).decodeToString()

        assertContains(sheet, "/Separation /CutContour")
        assertContains(sheet, "72.0 522.0 m 144.0 522.0 l 144.0 450.0 l 72.0 450.0 l h S")
        val stream = sheet.substringAfter("stream\n").substringBefore("\nendstream")
        assertContains(sheet, "/Length ${stream.length} >>")
        assertFalse(text.contains("CutContour"), "A card has nothing to cut inside the page")
    }

    @Test
    fun nothingAboutThePersonIsWrittenIntoTheFile() {
        for (word in listOf("/Info", "/Author", "/Title", "/CreationDate", "/Producer", "/Metadata", "LogDate")) {
            assertFalse(text.contains(word), word)
        }
    }
}
