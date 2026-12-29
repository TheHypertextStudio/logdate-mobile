package app.logdate.client.media.audio.transcription

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TranscriptClauseDifferTest {
    @Test
    fun `unchanged words preserve token id and firstSeen timestamp while moving to settled`() {
        val draft =
            TranscriptClauseDiffer.updateStreamingTokens(
                clauseId = 1L,
                previous = emptyList(),
                nextText = "going to",
                revision = 1L,
                nowMs = 100L,
            )

        val settled =
            TranscriptClauseDiffer.diffToSettled(
                clauseId = 1L,
                previous = draft,
                refinedText = "going to",
                utterance = null,
                revision = 2L,
                nowMs = 600L,
            )

        assertEquals(draft.map { it.id }, settled.map { it.id })
        assertEquals(draft.map { it.firstSeenEpochMs }, settled.map { it.firstSeenEpochMs })
        assertTrue(settled.all { it.phase == TranscriptTokenPhase.SETTLED && it.revisedFromText == null })
    }

    @Test
    fun `proper noun and contraction rewrites only morph changed words`() {
        val draft =
            TranscriptClauseDiffer.updateStreamingTokens(
                clauseId = 3L,
                previous = emptyList(),
                nextText = "their going to las vegas",
                revision = 1L,
                nowMs = 200L,
            )

        val settled =
            TranscriptClauseDiffer.diffToSettled(
                clauseId = 3L,
                previous = draft,
                refinedText = "They're going to Las Vegas.",
                utterance = null,
                revision = 2L,
                nowMs = 700L,
            )

        assertEquals(listOf("They're", "going", "to", "Las", "Vegas."), settled.map { it.text })
        assertEquals("their", settled[0].revisedFromText)
        assertNotEquals(draft[0].id, settled[0].id)
        assertEquals(draft[1].id, settled[1].id)
        assertNull(settled[1].revisedFromText)
        assertEquals(draft[2].id, settled[2].id)
        assertNull(settled[2].revisedFromText)
        assertEquals("las vegas", settled[3].revisedFromText)
        assertEquals("las vegas", settled[4].revisedFromText)
    }

    @Test
    fun `rtl arabic clause preserves unchanged token identity`() {
        val draft =
            TranscriptClauseDiffer.updateStreamingTokens(
                clauseId = 4L,
                previous = emptyList(),
                nextText = "مرحبا بالعالم اليوم",
                revision = 1L,
                nowMs = 100L,
            )

        val settled =
            TranscriptClauseDiffer.diffToSettled(
                clauseId = 4L,
                previous = draft,
                refinedText = "مرحبا بالعالم اليوم.",
                utterance = null,
                revision = 2L,
                nowMs = 400L,
            )

        assertEquals(draft[0].id, settled[0].id)
        assertEquals(draft[1].id, settled[1].id)
        assertEquals("اليوم", settled[2].revisedFromText)
    }

    @Test
    fun `oversized clauses fall back to prefix suffix diffing`() {
        val words = (0..140).map { "w$it" }
        val draft =
            TranscriptClauseDiffer.updateStreamingTokens(
                clauseId = 5L,
                previous = emptyList(),
                nextText = words.joinToString(" "),
                revision = 1L,
                nowMs = 10L,
            )
        val refinedWords = words.toMutableList().apply { this[70] = "CHANGED" }

        val settled =
            TranscriptClauseDiffer.diffToSettled(
                clauseId = 5L,
                previous = draft,
                refinedText = refinedWords.joinToString(" "),
                utterance = null,
                revision = 2L,
                nowMs = 50L,
            )

        assertEquals(draft[0].id, settled[0].id)
        assertEquals(draft[140].id, settled[140].id)
        assertEquals("w70", settled[70].revisedFromText)
        assertEquals("CHANGED", settled[70].text)
    }
}
