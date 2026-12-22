package app.logdate.ui.handwriting

import app.logdate.shared.model.HandwritingDocument
import app.logdate.shared.model.HandwritingPoint
import app.logdate.shared.model.HandwritingStroke
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class WrittenLinesTest {
    @Test
    fun `strokes become lines from top to bottom in the order they were written`() {
        val firstLine = listOf(letter(20f, 100f), letter(60f, 104f), letter(100f, 98f))
        val secondLine = listOf(letter(20f, 180f), letter(60f, 176f))
        // The last letter of the first line was added after the second line was finished.
        val page = page(firstLine.take(2) + secondLine + firstLine.last())

        assertEquals(listOf(listOf(20f, 60f, 100f), listOf(20f, 60f)), page.writtenLines().starts())
    }

    @Test
    fun `a dot joins the nearest line instead of making its own`() {
        val dot = stroke(HandwritingPoint(62f, 78f))
        val page = page(listOf(letter(20f, 100f), letter(60f, 100f), dot, letter(20f, 180f), letter(60f, 180f)))

        assertEquals(listOf(listOf(20f, 60f, 62f), listOf(20f, 60f)), page.writtenLines().starts())
    }

    @Test
    fun `highlighter and eraser marks are not words`() {
        val page = page(listOf(letter(20f, 100f).copy(tool = "highlighter"), letter(20f, 100f).copy(tool = "eraser")))

        assertEquals(emptyList(), page.writtenLines())
    }

    @Test
    fun `a moved and enlarged stroke is read where it now sits`() {
        val moved = letter(0f, 0f).copy(x = 40f, y = 300f, scaleX = 2f, scaleY = 2f)
        val line = page(listOf(moved)).writtenLines().single().single()

        assertEquals(40f to 280f, line.points.first())
        assertEquals(320f, line.bottom)
    }

    private fun page(strokes: List<HandwritingStroke>) = HandwritingDocument(strokes = strokes)

    private fun letter(
        left: Float,
        middle: Float,
    ) = stroke(HandwritingPoint(left, middle - 10f), HandwritingPoint(left + 20f, middle + 10f))

    private fun stroke(vararg points: HandwritingPoint) =
        HandwritingStroke(id = Uuid.random(), tool = "pen", color = "#253457", width = 3f, points = points.toList())

    private fun List<List<PlacedStroke>>.starts() = map { line -> line.map { it.points.first().first } }
}
