package app.logdate.client.media.audio.transcription

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class RecordingPiecesTest {
    @Test
    fun `a long recording is recognized piece by piece and its words keep their place`() =
        runTest {
            val progress = Progress(resumeFrom = null)

            val transcript = transcribeInPieces(progress, ::pieceFrom) { said(it) }

            assertEquals("piece 0 piece 50000 piece 100000", transcript.plainText)
            assertEquals(listOf(1_000L, 51_000L, 101_000L), transcript.utterances.map { it.startMs })
            assertEquals(listOf(1_000L, 51_000L, 101_000L), transcript.utterances.map { it.words.single().startMs })
            assertEquals(listOf(1, 2, 3), progress.reported.map { it.utterances.size })
        }

    @Test
    fun `the next try starts after the pieces already recognized`() =
        runTest {
            val earlier = TimedTranscript(listOf(TimedUtterance("Before", startMs = 1_000, endMs = 100_000)))
            val asked = mutableListOf<Long>()

            val transcript =
                transcribeInPieces(Progress(earlier), ::pieceFrom) {
                    asked += it
                    said(it)
                }

            assertEquals(listOf(100_000L), asked)
            assertEquals("Before piece 100000", transcript.plainText)
        }

    @Test
    fun `a silent piece does not end the transcript`() =
        runTest {
            val transcript = transcribeInPieces(null, ::pieceFrom) { if (it == 50_000L) null else said(it) }

            assertEquals("piece 0 piece 100000", transcript.plainText)
        }

    @Test
    fun `a piece ends at its quietest moment`() {
        assertEquals(3, quietestAfter(first = 2, loudness = listOf(0f, 0.5f, 0.4f, 0.1f, 0.3f)))
    }

    /** A recording of 120 seconds in pieces of 50 seconds at most. */
    private fun pieceFrom(fromMs: Long): RecordingPiece<Long>? =
        if (fromMs >= 120_000) null else RecordingPiece(fromMs, (fromMs + 50_000).coerceAtMost(120_000), audio = fromMs)

    private fun said(startMs: Long) =
        TimedUtterance("piece $startMs", startMs = 1_000, endMs = 2_000, words = listOf(TimedWord("piece", "piece", 1_000, 2_000)))

    private class Progress(
        override val resumeFrom: TimedTranscript?,
    ) : FileTranscriptionProgress {
        val reported = mutableListOf<TimedTranscript>()

        override suspend fun report(transcript: TimedTranscript) {
            reported += transcript
        }
    }
}
