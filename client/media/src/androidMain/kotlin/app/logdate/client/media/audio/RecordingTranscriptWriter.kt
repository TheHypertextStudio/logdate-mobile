package app.logdate.client.media.audio

import app.logdate.client.media.audio.transcription.TranscriptionPersistenceRetrier
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.toTranscriptDocument
import app.logdate.client.repository.transcription.TranscriptDocument
import app.logdate.client.repository.transcription.TranscriptDocumentStatus
import app.logdate.client.repository.transcription.TranscriptSource
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.client.repository.transcription.TranscriptionStatus
import app.logdate.client.repository.transcription.TranscriptionWorkToken
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

internal class RecordingTranscriptWriter(
    private val transcriptionRepository: TranscriptionRepository,
) {
    private val persistenceRetrier = TranscriptionPersistenceRetrier()

    suspend fun begin(
        noteId: Uuid,
        audioUri: String,
    ): RecordingTranscriptSession =
        RecordingTranscriptSession(transcriptionRepository.captureRecordingTranscript(noteId, audioUri))

    suspend fun persist(
        result: TranscriptionResult.Success,
        session: RecordingTranscriptSession,
    ): Boolean {
        if (result.text.isBlank() && !result.isFinal) return true
        val status =
            if (result.isFinal && !result.isRefining) {
                TranscriptionStatus.COMPLETED
            } else {
                TranscriptionStatus.IN_PROGRESS
            }
        val persisted =
            persistenceRetrier.persist {
                try {
                    session.mutex.withLock {
                        val work = session.work ?: return@withLock true
                        session.work =
                            transcriptionRepository.persistRecordingTranscript(work, document(result, status), status)
                        true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Napier.e("Recording transcript persistence attempt failed", e)
                    false
                }
            }
        return persisted
    }

    private fun document(
        result: TranscriptionResult.Success,
        status: TranscriptionStatus,
    ): TranscriptDocument {
        val source = if (result.isRefining) TranscriptSource.LOCAL_REFINEMENT else TranscriptSource.LOCAL_LIVE
        val documentStatus =
            if (status ==
                TranscriptionStatus.COMPLETED
            ) {
                TranscriptDocumentStatus.FINAL
            } else {
                TranscriptDocumentStatus.REFINING
            }
        return result.timedTranscript?.toTranscriptDocument(documentStatus, source)
            ?: TranscriptDocument.fromPlainText(result.text, documentStatus, source)
    }
}

internal class RecordingTranscriptSession(
    var work: TranscriptionWorkToken?,
) {
    val mutex = Mutex()
}

/**
 * Non-nullable handle for an in-flight recording's transcript ownership snapshot.
 *
 * [None] represents a session with no target note ID (e.g., Wear OS or tests); [Pending]
 * wraps the asynchronous ownership lookup launched alongside recorder startup.
 */
internal sealed interface TranscriptSessionHandle {
    fun cancel() = Unit

    data object None : TranscriptSessionHandle

    class Pending(
        private val deferred: Deferred<RecordingTranscriptSession?>,
    ) : TranscriptSessionHandle {
        suspend fun await(): RecordingTranscriptSession? = deferred.await()

        override fun cancel() = deferred.cancel()
    }
}

/**
 * Per-recording live-transcription state owned by [AndroidAudioRecordingManager].
 *
 * Grouping note identity, generation, ownership handle, input health, and live-output
 * health on one session object means stopping, restarting, or cancelling a recording simply
 * detaches this session instead of manually resetting loose booleans across the manager.
 */
internal class ActiveTranscriptionSession(
    val noteId: Uuid? = null,
    val generation: Long = 0L,
    val ownership: TranscriptSessionHandle = TranscriptSessionHandle.None,
    val inputHealth: TranscriptionInputHealth = TranscriptionInputHealth(),
) {
    @Volatile
    private var liveOutputState: LiveOutputState = LiveOutputState.NotStarted

    val liveSessionWasHealthy: Boolean
        get() = liveOutputState == LiveOutputState.Healthy && inputHealth.isHealthy

    fun markLiveStarted() {
        liveOutputState = LiveOutputState.Healthy
    }

    fun markLiveDegraded() {
        liveOutputState = LiveOutputState.Degraded
    }

    fun cancelOwnership() {
        ownership.cancel()
    }

    private enum class LiveOutputState {
        NotStarted,
        Healthy,
        Degraded,
    }
}
