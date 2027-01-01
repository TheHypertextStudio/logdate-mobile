package app.logdate.client.media.audio.transcription

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies the behavior of [TranscriptAccumulator] in assembling full transcripts from incremental updates.
 *
 * These tests ensure that the accumulator correctly handles the transition between partial,
 * real-time updates and finalized transcript segments, while maintaining proper string
 * concatenation and timing information for [TimedUtterance]s.
 */
class TranscriptAccumulatorTest {
    @Test
    fun `build returns empty when no segments or partial`() {
        val accumulator = TranscriptAccumulator()
        assertEquals("", accumulator.build())
    }

    @Test
    fun `build returns single segment`() {
        val accumulator = TranscriptAccumulator()
        accumulator.addSegment("Hello world.")
        assertEquals("Hello world.", accumulator.build())
    }

    @Test
    fun `build joins multiple segments`() {
        val accumulator = TranscriptAccumulator()
        accumulator.addSegment("Hello world.")
        accumulator.addSegment("How are you?")
        assertEquals("Hello world. How are you?", accumulator.build())
    }

    @Test
    fun `build returns partial when no segments`() {
        val accumulator = TranscriptAccumulator()
        accumulator.setPartial("hello")
        assertEquals("hello", accumulator.build())
    }

    @Test
    fun `build appends partial to segments`() {
        val accumulator = TranscriptAccumulator()
        accumulator.addSegment("Hello world.")
        accumulator.setPartial("how are")
        assertEquals("Hello world. how are", accumulator.build())
    }

    @Test
    fun `add segment clears partial`() {
        val accumulator = TranscriptAccumulator()
        accumulator.setPartial("hello world")
        accumulator.addSegment("Hello world.")
        assertEquals("Hello world.", accumulator.build())
    }

    @Test
    fun `build timed transcript returns accumulated utterances`() {
        val accumulator = TranscriptAccumulator()
        val utterance =
            TimedUtterance(
                text = "Hello world.",
                startMs = 0,
                endMs = 1000,
                words =
                    listOf(
                        TimedWord("Hello", "hello", 0, 500),
                        TimedWord("world", "world", 500, 1000),
                    ),
            )

        accumulator.addSegment("Hello world.", utterance)

        assertEquals(listOf(utterance), accumulator.buildTimedTranscript()?.utterances)
    }

    @Test
    fun `reset clears everything`() {
        val accumulator = TranscriptAccumulator()
        accumulator.addSegment("Hello world.")
        accumulator.setPartial("how")
        accumulator.reset()
        assertEquals("", accumulator.build())
        assertTrue(accumulator.buildLiveFrame().clauses.isEmpty())
    }

    @Test
    fun `refining an earlier clause leaves newer streaming clause intact`() {
        val accumulator = TranscriptAccumulator()
        val first = accumulator.nextClauseId()
        accumulator.updateStreamingTail(first, "their going to las vegas", startMs = 0L, nowMs = 100L)
        accumulator.commitDraftClause(first, "their going to las vegas", willRefine = true, nowMs = 500L)
        val draftFrame = accumulator.buildLiveFrame()
        assertEquals(TranscriptTokenPhase.REFINING, draftFrame.clauses[0].phase)
        assertEquals(500L, draftFrame.clauses[0].phaseChangedEpochMs)
        assertEquals(false, draftFrame.clauses[0].wasRefined)

        val second = accumulator.nextClauseId()
        accumulator.updateStreamingTail(second, "and then home", startMs = 1_000L, nowMs = 1_100L)

        val refinedUtterance =
            TimedUtterance(
                text = "They're going to Las Vegas.",
                startMs = 0L,
                endMs = 900L,
                words =
                    listOf(
                        TimedWord("They're", "they're", 0L, 200L),
                        TimedWord("going", "going", 200L, 350L),
                        TimedWord("to", "to", 350L, 450L),
                        TimedWord("Las", "las", 450L, 650L),
                        TimedWord("Vegas", "vegas", 650L, 900L),
                    ),
            )
        accumulator.replaceWithRefinedClause(first, "They're going to Las Vegas.", refinedUtterance, nowMs = 1_200L)

        assertEquals("They're going to Las Vegas. and then home", accumulator.build())
        val frame = accumulator.buildLiveFrame()
        assertEquals(2, frame.clauses.size)
        assertEquals(TranscriptTokenPhase.SETTLED, frame.clauses[0].phase)
        assertEquals(1_200L, frame.clauses[0].phaseChangedEpochMs)
        assertEquals(true, frame.clauses[0].wasRefined)
        assertEquals(TranscriptTokenPhase.STREAMING, frame.clauses[1].phase)
        assertEquals("their", frame.clauses[0].tokens[0].revisedFromText)
        assertEquals(listOf(refinedUtterance), accumulator.buildTimedTranscript()?.utterances)
    }
}
