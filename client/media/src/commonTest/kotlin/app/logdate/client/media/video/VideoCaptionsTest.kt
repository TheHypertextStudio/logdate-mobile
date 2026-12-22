package app.logdate.client.media.video

import app.logdate.client.media.audio.transcription.TimedTranscript
import app.logdate.client.media.audio.transcription.TimedUtterance
import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VideoCaptionsTest {
    @Test
    fun `a caption shows while its words are spoken and clears in the silence after`() {
        val captions =
            TimedTranscript(listOf(TimedUtterance("Here we go.", 1_000, 2_000), TimedUtterance("Watch out!", 5_000, 6_000)))
                .toSpokenCaptions()

        assertNull(captions.at(900))
        assertEquals("Here we go.", captions.at(1_000)?.text)
        assertEquals("Here we go.", captions.at(2_300)?.text)
        assertNull(captions.at(3_000))
        assertEquals("Watch out!", captions.at(5_500)?.text)
    }

    @Test
    fun `a long utterance becomes short captions that keep every word and stay in order`() {
        val words = (1..60).joinToString(" ") { "word$it" }
        val captions = TimedTranscript(listOf(TimedUtterance(words, 0, 30_000))).toSpokenCaptions()

        assertEquals(words, captions.joinToString(" ") { it.text })
        assertTrue(captions.all { it.text.length <= 64 })
        assertTrue(captions.zipWithNext().all { (one, two) -> one.endMs <= two.startMs && one.startMs < one.endMs })
        assertEquals(0, captions.first().startMs)
    }

    @Test
    fun `captions are written once for a video`() =
        runTest {
            var runs = 0
            val captions =
                videoCaptions {
                    runs++
                    spoken("Hello")
                }

            assertIs<VideoCaptionState.Ready>(captions.captionsFor("a"))
            captions.captionsFor("a")

            assertEquals(1, runs)
        }

    @Test
    fun `only the last videos are kept`() =
        runTest {
            val written = mutableListOf<String>()
            val captions =
                videoCaptions {
                    written += it
                    spoken("Hello")
                }

            repeat(21) { captions.captionsFor("video$it") }
            captions.captionsFor("video20")
            captions.captionsFor("video0")

            assertEquals(22, written.size)
            assertEquals("video0", written.last())
        }

    @Test
    fun `a failure can be tried again`() =
        runTest {
            var result: TranscriptionResult = TranscriptionResult.Error(TranscriptionFailure.AudioError)
            val captions = videoCaptions { result }

            assertEquals(VideoCaptionState.Failed, captions.captionsFor("a"))
            result = spoken("Hello")
            assertIs<VideoCaptionState.Ready>(captions.captionsFor("a"))
        }

    @Test
    fun `a video without sound or speech says so without failing`() =
        runTest {
            val silent = VideoCaptions(hasSound = { false }, transcribe = { error("Nothing to transcribe") })
            val wordless = videoCaptions { TranscriptionResult.Error(TranscriptionFailure.NoSpeechDetected) }

            assertEquals(VideoCaptionState.NoSpeech, silent.captionsFor("a"))
            assertEquals(VideoCaptionState.NoSpeech, wordless.captionsFor("a"))
        }

    private fun videoCaptions(transcribe: suspend (String) -> TranscriptionResult) =
        VideoCaptions(hasSound = { true }, transcribe = transcribe)

    private fun spoken(text: String) =
        TranscriptionResult.Success(text, TimedTranscript(listOf(TimedUtterance(text, 0, 1_000))), isFinal = true)
}
