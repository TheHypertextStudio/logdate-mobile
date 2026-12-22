package app.logdate.feature.postcards.fakes

import app.logdate.client.repository.transcription.TranscriptionData
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.client.repository.transcription.TranscriptionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.uuid.Uuid

/** A read-only [TranscriptionRepository] for tests. */
class FakeTranscriptionRepository(
    private val transcriptions: List<TranscriptionData> = emptyList(),
) : TranscriptionRepository {
    override fun observeAllTranscriptions(): Flow<List<TranscriptionData>> = flowOf(transcriptions)

    override suspend fun requestTranscription(noteId: Uuid): Boolean = false

    override suspend fun getTranscription(noteId: Uuid): TranscriptionData? = transcriptions.find { it.noteId == noteId }

    override fun observeTranscription(noteId: Uuid): Flow<TranscriptionData?> = flowOf(transcriptions.find { it.noteId == noteId })

    override suspend fun getPendingTranscriptions(): List<TranscriptionData> = emptyList()

    override suspend fun updateTranscription(
        noteId: Uuid,
        text: String?,
        status: TranscriptionStatus,
        errorMessage: String?,
    ): Boolean = false

    override suspend fun deleteTranscription(noteId: Uuid): Boolean = false
}
