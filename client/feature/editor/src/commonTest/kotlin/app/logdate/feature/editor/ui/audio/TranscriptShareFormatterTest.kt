package app.logdate.feature.editor.ui.audio

import app.logdate.client.media.audio.transcription.TimedTranscript
import app.logdate.client.media.audio.transcription.TimedUtterance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TranscriptShareFormatterTest {
    @Test
    fun `returns null for empty or whitespace transcripts`() {
        assertNull(TranscriptShareFormatter.format(ShareableTranscript()))
        assertNull(TranscriptShareFormatter.format(ShareableTranscript.fromPlainText(null)))
        assertNull(TranscriptShareFormatter.format(ShareableTranscript.fromPlainText("")))
        assertNull(TranscriptShareFormatter.format(ShareableTranscript.fromPlainText("   \n\t\r\n  ")))
        assertNull(
            TranscriptShareFormatter.format(
                ShareableTranscript.fromPlainText(
                    text = "   ",
                    title = "Morning walk",
                    date = "Dec 29, 2026",
                ),
            ),
        )
        assertFalse(ShareableTranscript.fromPlainText("   ").hasContent)
    }

    @Test
    fun `trims outer whitespace and collapses repeated spaces`() {
        val transcript = ShareableTranscript.fromPlainText("   The streets   were\t\tquiet\u00A0after rain.   ")
        assertEquals("The streets were quiet after rain.", TranscriptShareFormatter.format(transcript))
    }

    @Test
    fun `collapses excessive blank lines while preserving paragraph breaks`() {
        val raw =
            "\n\n  First thought on the walk.   \r\n\r\n\r\n" +
                "   Second thought by the river.  \n\n   Third thought at home.\n\n"
        val result = TranscriptShareFormatter.format(ShareableTranscript.fromPlainText(raw))
        assertEquals(
            "First thought on the walk.\n\nSecond thought by the river.\n\nThird thought at home.",
            result,
        )
    }

    @Test
    fun `formats structured timed transcript segments preserving timing metadata`() {
        val timed =
            TimedTranscript(
                listOf(
                    TimedUtterance("  First   phrase.  ", startMs = 0L, endMs = 2400L),
                    TimedUtterance("   ", startMs = 2400L, endMs = 3000L),
                    TimedUtterance("Second phrase by the ferry.", startMs = 3000L, endMs = 6200L),
                ),
            )
        val shareable =
            ShareableTranscript.fromTimedTranscript(
                transcript = timed,
                title = "  Evening\n  porch   notes  ",
                date = "  December 29, 2026  ",
                audioUri = "file:///evening-porch.m4a",
            )
        assertTrue(shareable.hasContent)
        assertEquals(2, shareable.segments.size)
        assertEquals(0L, shareable.segments[0].startMs)
        assertEquals(6200L, shareable.segments[1].endMs)
        assertEquals("Evening porch notes \u00B7 December 29, 2026", TranscriptShareFormatter.formatMetadata(shareable))
        assertEquals("First phrase.\n\nSecond phrase by the ferry.", TranscriptShareFormatter.formatBody(shareable))
        assertEquals(
            "Evening porch notes\nDecember 29, 2026\n\nFirst phrase.\n\nSecond phrase by the ferry.",
            TranscriptShareFormatter.format(shareable),
        )
    }

    @Test
    fun `skips blank optional headers cleanly`() {
        val titleOnly =
            ShareableTranscript.fromPlainText(
                text = "Quiet rain on the skylight.",
                title = "Rainy morning",
                date = "   ",
            )
        assertEquals("Rainy morning\n\nQuiet rain on the skylight.", TranscriptShareFormatter.format(titleOnly))

        val dateOnly =
            ShareableTranscript.fromPlainText(
                text = "Quiet rain on the skylight.",
                title = null,
                date = "December 29, 2026",
            )
        assertEquals("December 29, 2026\n\nQuiet rain on the skylight.", TranscriptShareFormatter.format(dateOnly))
        assertNull(TranscriptShareFormatter.formatMetadata(ShareableTranscript.fromPlainText("Only text")))
    }
}
