package app.logdate.feature.library.fakes

import app.logdate.client.repository.transcription.TranscriptDocument
import app.logdate.client.repository.transcription.TranscriptionData
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.client.repository.transcription.TranscriptionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.uuid.Uuid

/** Transcripts that already exist, by note. */
class FakeTranscriptionRepository(
    private val transcripts: Map<Uuid, TranscriptionData> = emptyMap(),
) : TranscriptionRepository {
    override suspend fun requestTranscription(noteId: Uuid): Boolean = false

    override suspend fun getTranscription(noteId: Uuid): TranscriptionData? = transcripts[noteId]

    override fun observeTranscription(noteId: Uuid): Flow<TranscriptionData?> = flowOf(transcripts[noteId])

    override suspend fun getPendingTranscriptions(): List<TranscriptionData> = emptyList()

    override suspend fun updateTranscription(
        noteId: Uuid,
        text: String?,
        status: TranscriptionStatus,
        errorMessage: String?,
    ): Boolean = false

    override suspend fun updateTranscriptDocument(
        noteId: Uuid,
        document: TranscriptDocument,
        status: TranscriptionStatus,
        errorMessage: String?,
    ): Boolean = false

    override suspend fun deleteTranscription(noteId: Uuid): Boolean = false
}
