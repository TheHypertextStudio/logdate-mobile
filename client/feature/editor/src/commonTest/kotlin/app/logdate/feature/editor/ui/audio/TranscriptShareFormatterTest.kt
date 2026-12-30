package app.logdate.feature.editor.ui.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TranscriptShareFormatterTest {
    @Test
    fun `returns null for null empty or whitespace transcripts`() {
        assertNull(TranscriptShareFormatter.format(null))
        assertNull(TranscriptShareFormatter.format(""))
        assertNull(TranscriptShareFormatter.format("   \n\t\r\n  "))
        assertNull(TranscriptShareFormatter.format("   ", title = "Morning walk", date = "Dec 29, 2026"))
    }

    @Test
    fun `trims outer whitespace and collapses repeated spaces`() {
        val result = TranscriptShareFormatter.format("   The streets   were\t\tquiet\u00A0after rain.   ")
        assertEquals("The streets were quiet after rain.", result)
    }

    @Test
    fun `collapses excessive blank lines while preserving paragraph breaks`() {
        val raw =
            "\n\n  First thought on the walk.   \r\n\r\n\r\n" +
                "   Second thought by the river.  \n\n   Third thought at home.\n\n"
        val result = TranscriptShareFormatter.format(raw)
        assertEquals(
            "First thought on the walk.\n\nSecond thought by the river.\n\nThird thought at home.",
            result,
        )
    }

    @Test
    fun `prepends cleaned title and date headers when provided`() {
        val result =
            TranscriptShareFormatter.format(
                transcript = "We stayed on the porch until the stars came out.",
                title = "  Evening\n  porch   notes  ",
                date = "  December 29, 2026  ",
            )
        assertEquals(
            "Evening porch notes\nDecember 29, 2026\n\nWe stayed on the porch until the stars came out.",
            result,
        )
    }

    @Test
    fun `skips blank optional headers cleanly`() {
        val titleOnly =
            TranscriptShareFormatter.format(
                transcript = "Quiet rain on the skylight.",
                title = "Rainy morning",
                date = "   ",
            )
        assertEquals("Rainy morning\n\nQuiet rain on the skylight.", titleOnly)

        val dateOnly =
            TranscriptShareFormatter.format(
                transcript = "Quiet rain on the skylight.",
                title = null,
                date = "December 29, 2026",
            )
        assertEquals("December 29, 2026\n\nQuiet rain on the skylight.", dateOnly)
    }
}
