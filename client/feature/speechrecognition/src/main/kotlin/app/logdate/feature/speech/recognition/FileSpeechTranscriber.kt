package app.logdate.feature.speech.recognition

import app.logdate.client.media.audio.transcription.FileTranscriptionProgress
import app.logdate.client.media.audio.transcription.TimedTranscript
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Recognizes a recording's speech as it is found, so only the run being recognized is in memory however long the
 * recording is. Speech an earlier try already recognized is skipped.
 */
internal class FileSpeechTranscriber(
    private val progress: FileTranscriptionProgress?,
    private val nextSegment: () -> SpokenSegment?,
    private val recognize: suspend (FloatArray) -> String?,
) {
    private val spoken =
        progress
            ?.resumeFrom
            ?.utterances
            .orEmpty()
            .toMutableList()
    private val recognizedUntil = spoken.lastOrNull()?.endMs ?: 0L

    val transcript: TimedTranscript get() = TimedTranscript(spoken.toList())

    /** Recognizes every run of speech found so far. */
    suspend fun recognizeFound() {
        while (true) {
            currentCoroutineContext().ensureActive()
            val segment = nextSegment() ?: return
            if (segment.endMs <= recognizedUntil) continue
            val utterance = recognize(segment.samples)?.let(segment::timed) ?: continue
            spoken += utterance
            progress?.report(transcript)
        }
    }
}
