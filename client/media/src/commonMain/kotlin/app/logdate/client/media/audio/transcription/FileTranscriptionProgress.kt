package app.logdate.client.media.audio.transcription

import app.logdate.client.repository.transcription.TranscriptDocument
import app.logdate.client.repository.transcription.TranscriptDocumentStatus
import app.logdate.client.repository.transcription.TranscriptSource

/**
 * What an earlier try at a recording already recognized, and where this try reports what it adds.
 *
 * The system can stop background work after a few minutes, so a long recording is transcribed over several tries.
 */
interface FileTranscriptionProgress {
    /** The words from the start of the recording that need no second pass, or null to start at the beginning. */
    val resumeFrom: TimedTranscript?

    /** Reports everything recognized so far, [resumeFrom] included. */
    suspend fun report(transcript: TimedTranscript)
}

/** Marks the segments a file transcription has finished, apart from words heard while recording. */
private const val PROGRESS_SEGMENT_PREFIX = "file-"

/** The words an unfinished file transcription saved in this document. */
internal fun TranscriptDocument.fileProgress(): TimedTranscript? =
    segments
        .filter { it.segmentId.startsWith(PROGRESS_SEGMENT_PREFIX) }
        .sortedBy { it.startMs }
        .map { segment ->
            TimedUtterance(
                text = segment.text,
                startMs = segment.startMs,
                endMs = segment.endMs,
                words = segment.words.map { TimedWord(it.text, it.normalizedText, it.startMs, it.endMs) },
            )
        }.takeIf { it.isNotEmpty() }
        ?.let(::TimedTranscript)

/**
 * This document with [transcript] in place of the words it covers. Words heard while recording stay after it, so
 * nothing already readable is lost while the rest is transcribed. Null when those words have no times to place them by.
 */
internal fun TranscriptDocument?.withFileProgress(transcript: TimedTranscript): TranscriptDocument? {
    val recognizedUntil = transcript.utterances.maxOfOrNull { it.endMs } ?: return null
    val heardLive = this?.segments.orEmpty().filterNot { it.segmentId.startsWith(PROGRESS_SEGMENT_PREFIX) }
    if (heardLive.any { it.endMs == 0L }) return null
    val recognized =
        transcript
            .toTranscriptDocument(TranscriptDocumentStatus.LISTENING, TranscriptSource.LOCAL_REFINEMENT)
            .segments
            .mapIndexed { index, segment -> segment.copy(segmentId = PROGRESS_SEGMENT_PREFIX + index) }
    return (this ?: TranscriptDocument()).copy(
        status = TranscriptDocumentStatus.LISTENING,
        segments = recognized + heardLive.filter { it.startMs >= recognizedUntil },
    )
}
