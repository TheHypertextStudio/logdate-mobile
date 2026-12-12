package app.logdate.client.data.restore

import app.logdate.client.data.transcription.decodedDocument
import app.logdate.client.data.transcription.toTranscriptionData
import app.logdate.client.database.entities.TranscriptionEntity
import app.logdate.client.database.entities.TranscriptionStatus
import app.logdate.client.domain.restore.archive3.NativeArchive3TranscriptionWork
import app.logdate.client.domain.restore.archive3.NativeArchive3TranscriptionWork.Phase
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.transcription.TranscriptDocument
import app.logdate.client.repository.transcription.TranscriptDocumentStatus
import kotlin.uuid.Uuid

/**
 * Carries each recording's transcript on its note and its unfinished transcription as archive 3.1 work.
 *
 * - A final transcript of the current recording travels on its note, with no work. The receiver does not
 *   refine a final transcript, so a refinement Android still had queued for it stays behind.
 * - Unfinished work travels as one job. A partial transcript stays on the note and the job builds on it.
 * - A transcript of an earlier recording (the audio changed after it was made) does not describe the bytes
 *   being moved. Android discards it when it transcribes again, so it stays behind and the job starts over.
 * - A recording that has never been queued has no job. A receiver that transcribes does so anyway.
 *
 * Android keeps no attempt count or retry time for a job. A failed job carries one attempt, the least it made,
 * and no retry time, so a receiver that transcribes retries it right away, as Android does on its next launch.
 */
internal object NativeArchive3Transcripts {
    data class Carried(
        val notes: List<JournalNote>,
        val work: List<NativeArchive3TranscriptionWork>,
        val unsupported: Set<String>,
    )

    fun carry(
        notes: List<JournalNote>,
        rows: List<TranscriptionEntity>,
    ): Carried {
        val unsupported = mutableSetOf<String>()
        val recordings = notes.filterIsInstance<JournalNote.Audio>().associateBy { it.uid }
        if (rows.map { it.noteId }.distinct().size != rows.size) unsupported += "repeatedTranscription"
        if (rows.any { it.noteId !in recordings }) unsupported += "transcriptionWithoutRecording"
        val transcripts = mutableMapOf<Uuid, TranscriptDocument?>()
        val work = mutableListOf<NativeArchive3TranscriptionWork>()
        for (row in rows) {
            val note = recordings[row.noteId] ?: continue
            if (row.documentJson != null && row.decodedDocument() == null) {
                unsupported += "transcriptUnreadable"
                continue
            }
            val current =
                (row.mediaUri == null || row.mediaUri == note.mediaRef) &&
                    (row.mediaDurationMs == null || row.mediaDurationMs == note.durationMs)
            val document = row.toTranscriptionData().transcriptDocument?.takeIf { current }
            if (document != null && !receiverAccepts(document)) {
                unsupported += "transcriptInvalid"
                continue
            }
            transcripts[row.noteId] = document
            // The receiver never transcribes again over a final transcript, so a job for one would never run.
            if (document != null && receiverTreatsAsFinal(document)) continue
            val phase =
                when {
                    !current && row.status == TranscriptionStatus.COMPLETED -> Phase.COMPLETED
                    row.status == TranscriptionStatus.FAILED -> Phase.RETRY
                    document != null && document.segments.isNotEmpty() -> Phase.REFINING
                    row.status == TranscriptionStatus.IN_PROGRESS -> Phase.RUNNING
                    else -> Phase.QUEUED
                }
            work +=
                NativeArchive3TranscriptionWork(
                    id = row.id,
                    entryId = row.noteId,
                    sourcePhase = phase,
                    baseTranscriptRevision = document?.revision,
                    attempts = if (phase == Phase.RETRY) 1 else 0,
                )
        }
        val carried =
            notes.map { note ->
                if (note is JournalNote.Audio &&
                    note.uid in transcripts
                ) {
                    note.copy(transcript = transcripts[note.uid])
                } else {
                    note
                }
            }
        return Carried(carried, work, unsupported)
    }

    /** The receiving app's own transcript validity rules, so a transcript it would refuse fails here instead. */
    internal fun receiverAccepts(document: TranscriptDocument): Boolean {
        val confidence = { value: Float? -> value == null || (value.isFinite() && value in 0f..1f) }
        return document.revision >= 0 &&
            document.language.isNotEmpty() &&
            document.segments
                .map { it.segmentId }
                .toSet()
                .size == document.segments.size &&
            document.segments.all { segment ->
                segment.startMs >= 0 &&
                    confidence(segment.confidence) &&
                    segment.words.all { it.startMs >= 0 && it.endMs >= it.startMs && confidence(it.confidence) }
            } &&
            document.speakers
                .map { it.speakerId }
                .toSet()
                .size == document.speakers.size &&
            document.speakers.none { it.speakerId.isEmpty() } &&
            document.soundTags.all { tag ->
                tag.name.isNotEmpty() && tag.startMs >= 0 && (tag.durationMs ?: 0) >= 0 && confidence(tag.confidence)
            }
    }

    /** The receiver never transcribes a recording whose transcript it considers final. */
    private fun receiverTreatsAsFinal(document: TranscriptDocument): Boolean =
        document.status == TranscriptDocumentStatus.FINAL && document.segments.all { it.isFinal }
}
