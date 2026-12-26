package app.logdate.feature.speech.recognition

import app.logdate.client.media.audio.transcription.FileTranscriptionProgress
import app.logdate.client.media.audio.transcription.TimedTranscript
import app.logdate.client.media.audio.transcription.TimedUtterance
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals

class FileSpeechTranscriberTest {
    private val second = SherpaOnnxVadProvider.SAMPLE_RATE

    @Test
    fun `each run of speech is recognized and reported as it is found`() =
        runBlocking {
            val found = ArrayDeque(listOf(speechAt(0)))
            val progress = Progress(resumeFrom = null)
            val transcriber = FileSpeechTranscriber(progress, found::removeFirstOrNull) { "words" }

            transcriber.recognizeFound()
            assertEquals(1, transcriber.transcript.utterances.size)

            found += speechAt(2)
            transcriber.recognizeFound()
            assertEquals(listOf(0L, 2_000L), transcriber.transcript.utterances.map { it.startMs })
            assertEquals(listOf(1, 2), progress.reported.map { it.utterances.size })
        }

    @Test
    fun `speech an earlier try recognized is not recognized again`() =
        runBlocking {
            val found = ArrayDeque(listOf(speechAt(0), speechAt(2), speechAt(4)))
            val earlier = TimedTranscript(listOf(TimedUtterance("One", 0, 1_000), TimedUtterance("Two", 2_000, 3_000)))
            var recognized = 0
            val transcriber =
                FileSpeechTranscriber(Progress(earlier), found::removeFirstOrNull) {
                    recognized++
                    "Three"
                }

            transcriber.recognizeFound()

            assertEquals(1, recognized)
            assertEquals("One Two Three", transcriber.transcript.plainText)
        }

    private fun speechAt(startSecond: Int) = SpokenSegment(startSample = startSecond * second, samples = FloatArray(second))

    private class Progress(
        override val resumeFrom: TimedTranscript?,
    ) : FileTranscriptionProgress {
        val reported = mutableListOf<TimedTranscript>()

        override suspend fun report(transcript: TimedTranscript) {
            reported += transcript
        }
    }
}
