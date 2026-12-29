package app.logdate.client.media.audio.transcription

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Tests the logic for reconstructing timed utterances from raw transcription tokens and timestamps.
 *
 * The primary focus is on [TimedTranscriptBuilder.buildUtterance], ensuring it correctly
 * handles token-to-word reconstruction (including BPE/SentencePiece subword joining) and
 * maintains accurate timing for each word within the utterance.
 */
class TimedTranscriptBuilderTest {
    @Test
    fun `build utterance groups sentence piece tokens into words`() {
        val utterance =
            assertNotNull(
                TimedTranscriptBuilder.buildUtterance(
                    text = "hello world",
                    utteranceStartMs = 1200,
                    utteranceConsumedMs = 900,
                    tokens = listOf("▁hello", "▁wor", "ld"),
                    timestampsSeconds = listOf(0.0f, 0.42f, 0.61f),
                ),
            )

        assertEquals("hello world", utterance.text)
        assertEquals(2, utterance.words.size)
        assertEquals("hello", utterance.words[0].text)
        assertEquals("world", utterance.words[1].text)
        assertEquals(1200, utterance.startMs)
        assertEquals(1620, utterance.words[1].startMs)
    }

    @Test
    fun `build utterance skips punctuation tokens in searchable word list`() {
        val utterance =
            assertNotNull(
                TimedTranscriptBuilder.buildUtterance(
                    text = "hello, world!",
                    utteranceStartMs = 0,
                    utteranceConsumedMs = 1200,
                    tokens = listOf("▁hello", ",", "▁world", "!"),
                    timestampsSeconds = listOf(0.0f, 0.30f, 0.55f, 0.92f),
                ),
            )

        assertEquals(listOf("hello", "world"), utterance.words.map { it.normalizedText })
        assertEquals("hello, world!", utterance.text)
    }

    @Test
    fun `build utterance clamps negative token timestamps to zero`() {
        val utterance =
            assertNotNull(
                TimedTranscriptBuilder.buildUtterance(
                    text = "hello",
                    utteranceStartMs = 0,
                    utteranceConsumedMs = 500,
                    tokens = listOf("▁hello"),
                    timestampsSeconds = listOf(-0.25f),
                ),
            )

        assertEquals(0L, utterance.startMs)
        assertEquals(0L, utterance.words.single().startMs)
    }

    @Test
    fun `build utterance drops parakeet special control tokens`() {
        val utterance =
            assertNotNull(
                TimedTranscriptBuilder.buildUtterance(
                    text = "Hello world.",
                    utteranceStartMs = 100L,
                    utteranceConsumedMs = 900L,
                    tokens = listOf("<|startoftranscript|>", "<|pnc|>", "<|itn|>", "▁Hello", "▁world", ".", "<|endoftext|>"),
                    timestampsSeconds = listOf(0f, 0f, 0f, 0.1f, 0.4f, 0.7f, 0.8f),
                ),
            )

        assertEquals(listOf("Hello", "world"), utterance.words.map { it.text })
        assertEquals(200L, utterance.startMs)
    }
}
