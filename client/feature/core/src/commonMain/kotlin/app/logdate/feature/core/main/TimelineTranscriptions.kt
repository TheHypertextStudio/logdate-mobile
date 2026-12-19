package app.logdate.feature.core.main

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.logdate.client.repository.transcription.TranscriptionData
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.client.repository.transcription.TranscriptionStatus
import app.logdate.ui.audio.TranscriptionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/**
 * Transcripts for the voice notes a timeline surface shows: it watches only the visible notes,
 * starts transcription for any that have none, and gives the cards one stable lookup holder.
 * The home timeline and an opened day each own one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class TimelineTranscriptions(
    private val repository: TranscriptionRepository,
    private val scope: CoroutineScope,
) {
    private val visibleAudioNoteIds = MutableStateFlow<Set<Uuid>>(emptySet())
    private val autoRequestedNoteIds = mutableSetOf<Uuid>()

    /** Snapshot state, so one card's transcript recomposes it without replacing [state]. */
    private var snapshot by mutableStateOf<Map<Uuid, TranscriptionData?>>(emptyMap())

    val state: StateFlow<TranscriptionState> =
        MutableStateFlow(
            TranscriptionState(
                requestTranscription = ::request,
                getTranscriptionText = { noteId ->
                    snapshot[noteId]
                        ?.text
                        ?.trim()
                        ?.takeIf(String::isNotEmpty)
                },
                isTranscriptionInProgress = { noteId -> snapshot[noteId]?.status == TranscriptionStatus.IN_PROGRESS },
                getTranscriptionError = { noteId ->
                    snapshot[noteId]
                        ?.takeIf { it.status == TranscriptionStatus.FAILED }
                        ?.errorMessage
                },
                getTranscriptionStatus = { noteId -> snapshot[noteId]?.status },
            ),
        ).asStateFlow()

    init {
        scope.launch {
            visibleAudioNoteIds
                .flatMapLatest(::observe)
                .onEach { transcriptions ->
                    snapshot = transcriptions
                    requestMissing(transcriptions)
                }.collect {}
        }
    }

    fun updateVisibleAudioNoteIds(noteIds: Set<Uuid>) {
        visibleAudioNoteIds.value = noteIds
    }

    private fun observe(noteIds: Set<Uuid>): Flow<Map<Uuid, TranscriptionData?>> {
        val sortedIds = noteIds.sorted()
        if (sortedIds.isEmpty()) return flowOf(emptyMap())
        return combine(sortedIds.map { noteId -> repository.observeTranscription(noteId).map { noteId to it } }) { it.toMap() }
    }

    private fun request(noteId: Uuid) {
        scope.launch { repository.requestTranscription(noteId) }
    }

    private fun requestMissing(transcriptions: Map<Uuid, TranscriptionData?>) {
        autoRequestableTimelineTranscriptionIds(visibleAudioNoteIds.value, transcriptions, autoRequestedNoteIds).forEach { noteId ->
            autoRequestedNoteIds.add(noteId)
            scope.launch {
                if (!repository.requestTranscription(noteId)) autoRequestedNoteIds.remove(noteId)
            }
        }
    }
}

internal fun autoRequestableTimelineTranscriptionIds(
    visibleNoteIds: Set<Uuid>,
    transcriptions: Map<Uuid, TranscriptionData?>,
    alreadyRequestedNoteIds: Set<Uuid>,
): Set<Uuid> =
    visibleNoteIds
        .filterNot { noteId -> noteId in alreadyRequestedNoteIds }
        .filter { noteId ->
            when (transcriptions[noteId]?.status) {
                null,
                TranscriptionStatus.FAILED,
                -> true

                TranscriptionStatus.COMPLETED,
                TranscriptionStatus.IN_PROGRESS,
                TranscriptionStatus.PENDING,
                -> false
            }
        }.toSet()
