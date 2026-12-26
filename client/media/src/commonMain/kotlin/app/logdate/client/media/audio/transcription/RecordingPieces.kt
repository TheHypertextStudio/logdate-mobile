package app.logdate.client.media.audio.transcription

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Part of a recording, short enough for a recognizer that takes only a little audio at a time. */
internal class RecordingPiece<T>(
    val startMs: Long,
    val endMs: Long,
    val audio: T,
) {
    /** Moves words timed from the start of this piece to where they were spoken in the recording. */
    fun place(speech: TimedUtterance): TimedUtterance =
        speech.copy(
            startMs = (startMs + speech.startMs).coerceAtMost(endMs),
            // The whole piece has been heard, so the next try starts after it.
            endMs = endMs,
            words = speech.words.map { it.copy(startMs = startMs + it.startMs, endMs = startMs + it.endMs) },
        )
}

/**
 * Transcribes a recording one piece at a time, so only one is in memory however long the recording is. Starts after
 * what an earlier try recognized.
 */
internal suspend fun <T> transcribeInPieces(
    progress: FileTranscriptionProgress?,
    nextPiece: suspend (fromMs: Long) -> RecordingPiece<T>?,
    recognize: suspend (T) -> TimedUtterance?,
): TimedTranscript {
    val spoken =
        progress
            ?.resumeFrom
            ?.utterances
            .orEmpty()
            .toMutableList()
    var heardUntil = spoken.lastOrNull()?.endMs ?: 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val piece = nextPiece(heardUntil) ?: return TimedTranscript(spoken)
        recognize(piece.audio)?.let { speech ->
            spoken += piece.place(speech)
            progress?.report(TimedTranscript(spoken.toList()))
        }
        heardUntil = piece.endMs
    }
}

/** The quietest of [loudness] from [first] on, where a cut is least likely to split a word. */
internal fun quietestAfter(
    first: Int,
    loudness: List<Float>,
): Int = (first..loudness.lastIndex).minBy { loudness[it] }
