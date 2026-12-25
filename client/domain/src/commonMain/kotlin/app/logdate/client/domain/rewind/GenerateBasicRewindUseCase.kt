package app.logdate.client.domain.rewind

import app.logdate.client.domain.media.IndexMediaForPeriodUseCase
import app.logdate.client.domain.notes.FetchNotesForDayUseCase
import app.logdate.client.intelligence.AIResult
import app.logdate.client.intelligence.entity.people.PeopleExtractor
import app.logdate.client.intelligence.rewind.strategy.AudioEntryWithTranscript
import app.logdate.client.intelligence.rewind.strategy.RewindInput
import app.logdate.client.intelligence.rewind.strategy.RewindStrategySelector
import app.logdate.client.media.MediaManager
import app.logdate.client.media.MediaObject
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.location.LocationHistoryRepository
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.client.repository.rewind.RewindGenerationManager
import app.logdate.client.repository.rewind.RewindRepository
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.shared.model.Rewind
import app.logdate.shared.model.RewindGenerationRequest
import app.logdate.shared.model.RewindViewHistory
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Use case for generating a narrative-driven rewind for a given time period.
 *
 * This use case is a thin orchestration layer — it collects the period's text entries,
 * media, people, and location history, hands them to the tier-aware strategy chosen by
 * [RewindStrategySelector], and saves the produced Rewind. All real work (narrative
 * synthesis, curation, sequencing, fallback handling) lives inside the strategies.
 */
class GenerateBasicRewindUseCase(
    private val rewindRepository: RewindRepository,
    private val generationManager: RewindGenerationManager,
    private val fetchNotesForDay: FetchNotesForDayUseCase,
    private val indexedMediaRepository: IndexedMediaRepository,
    private val indexMediaForPeriod: IndexMediaForPeriodUseCase,
    private val generateRewindTitle: GenerateRewindTitleUseCase,
    private val strategySelector: RewindStrategySelector,
    private val peopleExtractor: PeopleExtractor,
    private val locationHistoryRepository: LocationHistoryRepository,
    private val transcriptionRepository: TranscriptionRepository,
    private val mediaManager: MediaManager,
) {
    private companion object {
        private val DEFAULT_WAIT_TIMEOUT = 5.seconds
        private val DEFAULT_POLL_INTERVAL = 1.seconds
    }

    /**
     * Generates a Rewind for the specified time period.
     *
     * @param startTime Start of the time period (inclusive)
     * @param endTime End of the time period (exclusive)
     * @param waitTimeout Maximum time to wait for an in-progress generation
     * @param pollInterval How frequently to check generation status when waiting
     * @param replaceExisting Existing Rewind to update atomically after generation succeeds
     */
    suspend operator fun invoke(
        startTime: Instant,
        endTime: Instant,
        waitTimeout: Duration = DEFAULT_WAIT_TIMEOUT,
        pollInterval: Duration = DEFAULT_POLL_INTERVAL,
        replaceExisting: Rewind? = null,
    ): GenerateBasicRewindResult {
        Napier.d("Generating rewind for period: $startTime to $endTime")

        if (generationManager.isGenerationInProgress(startTime, endTime)) {
            Napier.i("Rewind generation already in progress for this period")
            if (waitForExistingGeneration(startTime, endTime, waitTimeout, pollInterval)) {
                rewindRepository.getRewindBetween(startTime, endTime).firstOrNull()?.let { existingRewind ->
                    return GenerateBasicRewindResult.Success(existingRewind)
                }
            }
            return GenerateBasicRewindResult.AlreadyInProgress
        }

        val request =
            try {
                generationManager.requestGeneration(startTime, endTime)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Napier.e("Failed to create generation request", e)
                return GenerateBasicRewindResult.Error(
                    "Failed to initiate rewind generation: ${e.message ?: "Unknown error"}",
                    e,
                )
            }

        var persisted = false
        try {
            val allTextEntries = mutableListOf<JournalNote.Text>()
            val allAudioEntries = mutableListOf<JournalNote.Audio>()
            val allImageEntries = mutableListOf<JournalNote.Image>()
            val allVideoEntries = mutableListOf<JournalNote.Video>()
            val timezone = TimeZone.currentSystemDefault()
            var currentDate = startTime.toLocalDateTime(timezone).date
            if (startTime < endTime) {
                val lastIncludedDate =
                    endTime
                        .minus(1.nanoseconds)
                        .toLocalDateTime(timezone)
                        .date
                while (currentDate <= lastIncludedDate) {
                    val notesForDay = fetchNotesForDay(currentDate).firstOrNull() ?: emptyList()
                    allTextEntries.addAll(
                        notesForDay.filterIsInstance<JournalNote.Text>().filter {
                            it.creationTimestamp >= startTime && it.creationTimestamp < endTime
                        },
                    )
                    allAudioEntries.addAll(
                        notesForDay.filterIsInstance<JournalNote.Audio>().filter {
                            it.creationTimestamp >= startTime && it.creationTimestamp < endTime
                        },
                    )
                    allImageEntries.addAll(
                        notesForDay.filterIsInstance<JournalNote.Image>().filter {
                            it.creationTimestamp >= startTime && it.creationTimestamp < endTime
                        },
                    )
                    allVideoEntries.addAll(
                        notesForDay.filterIsInstance<JournalNote.Video>().filter {
                            it.creationTimestamp >= startTime && it.creationTimestamp < endTime
                        },
                    )
                    currentDate = currentDate.plus(1, DateTimeUnit.DAY)
                }
            }

            val mediaItems =
                allImageEntries.mapNotNull { note ->
                    if (runCatching { mediaManager.exists(note.mediaRef) }.getOrDefault(false)) {
                        IndexedMedia.Image(note.uid, note.mediaRef, note.creationTimestamp, note.caption)
                    } else {
                        Napier.w("Skipping unavailable image in Rewind: ${note.uid}")
                        null
                    }
                } +
                    allVideoEntries.mapNotNull { note ->
                        val video =
                            runCatching {
                                if (mediaManager.exists(note.mediaRef)) mediaManager.getMedia(note.mediaRef) as? MediaObject.Video else null
                            }.getOrNull()
                        if (video == null) {
                            Napier.w("Skipping unavailable video in Rewind: ${note.uid}")
                            null
                        } else {
                            IndexedMedia.Video(note.uid, note.mediaRef, note.creationTimestamp, note.caption, video.duration)
                        }
                    }

            if (allTextEntries.isEmpty() && mediaItems.isEmpty() && allAudioEntries.isEmpty()) {
                updateGenerationStatus(
                    request.id,
                    RewindGenerationRequest.Status.FAILED,
                    "No content available for rewind",
                )
                return GenerateBasicRewindResult.NoContent
            }

            // Transcription is eventual, not guaranteed — capture whatever's available
            // right now (COMPLETED text, or null if still PENDING/IN_PROGRESS/failed)
            // rather than waiting. An audio entry with no transcript yet still counts
            // as a moment that happened; it just can't be quoted.
            val audioEntriesWithTranscripts =
                allAudioEntries.map { audio ->
                    val transcription = runCatching { transcriptionRepository.getTranscription(audio.uid) }.getOrNull()
                    AudioEntryWithTranscript(
                        audio = audio,
                        transcriptionText = transcription?.text?.takeUnless { it.isBlank() },
                    )
                }

            // Extract people for narrative + curation signals.
            val people =
                allTextEntries
                    .flatMap { entry ->
                        when (
                            val result =
                                peopleExtractor.extractPeople(
                                    documentId = entry.uid.toString(),
                                    text = entry.content,
                                )
                        ) {
                            is AIResult.Success -> result.value
                            is AIResult.Unavailable -> emptyList()
                            is AIResult.Error -> emptyList()
                        }
                    }.distinctBy { it.name }

            val locationHistory =
                runCatching { locationHistoryRepository.getLocationHistoryBetween(startTime, endTime) }
                    .getOrElse { emptyList() }

            val input =
                RewindInput(
                    periodStart = startTime,
                    periodEnd = endTime,
                    textEntries = allTextEntries,
                    audioEntries = audioEntriesWithTranscripts,
                    media = mediaItems,
                    people = people,
                    locationHistory = locationHistory,
                    weekId = "${startTime.toLocalDateTime(timezone).date}",
                )

            val strategy = strategySelector.select()
            Napier.d("Selected strategy: ${strategy.name}")
            val output = strategy.produce(input)
            Napier.d(
                "Strategy ${output.provenance.strategy} produced ${output.content.size} panels" +
                    (output.provenance.fellBackFrom?.let { " (fell back from $it)" } ?: ""),
            )

            val titleInfo = generateRewindTitle(startTime, endTime)
            val rewind =
                Rewind(
                    uid = replaceExisting?.uid ?: Uuid.random(),
                    startDate = startTime,
                    endDate = endTime,
                    generationDate = Clock.System.now(),
                    label = titleInfo.label,
                    title = titleInfo.title,
                    content = output.content,
                    metadata = output.metadata.copy(milestones = replaceExisting?.metadata?.milestones.orEmpty()),
                    viewHistory = replaceExisting?.viewHistory ?: RewindViewHistory.Unviewed,
                )

            // A saved story can immediately replace this collector. Finish its short local
            // commit and request completion together before honoring that cancellation.
            withContext(NonCancellable) {
                if (replaceExisting == null) {
                    rewindRepository.saveRewind(rewind)
                } else {
                    rewindRepository.replaceRewind(replaceExisting.uid, rewind)
                }
                persisted = true
                updateGenerationStatus(request.id, RewindGenerationRequest.Status.COMPLETED)
            }
            return GenerateBasicRewindResult.Success(rewind)
        } catch (cancelled: CancellationException) {
            if (!persisted) {
                withContext(NonCancellable) {
                    updateGenerationStatus(request.id, RewindGenerationRequest.Status.CANCELLED)
                }
            }
            throw cancelled
        } catch (e: Exception) {
            Napier.e("Failed to generate rewind", e)
            withContext(NonCancellable) {
                updateGenerationStatus(request.id, RewindGenerationRequest.Status.FAILED, e.message)
            }
            return GenerateBasicRewindResult.Error(
                "Failed to generate rewind: ${e.message ?: "Unknown error"}",
                e,
            )
        }
    }

    private suspend fun waitForExistingGeneration(
        startTime: Instant,
        endTime: Instant,
        timeout: Duration,
        pollInterval: Duration,
    ): Boolean {
        val endWaitTime = Clock.System.now() + timeout
        var waited = Duration.ZERO
        while (Clock.System.now() < endWaitTime && (pollInterval <= Duration.ZERO || waited < timeout)) {
            rewindRepository.getRewindBetween(startTime, endTime).firstOrNull()?.let { return true }
            if (!generationManager.isGenerationInProgress(startTime, endTime)) {
                Napier.w("Generation no longer in progress but no rewind found")
                return false
            }
            delay(pollInterval)
            waited += pollInterval
        }
        return false
    }

    private suspend fun updateGenerationStatus(
        requestId: Uuid,
        status: RewindGenerationRequest.Status,
        details: String? = null,
    ) {
        try {
            if (status == RewindGenerationRequest.Status.CANCELLED) {
                generationManager.cancelGeneration(requestId)
            } else {
                generationManager.updateRequestStatus(requestId, status, details)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Napier.e("Failed to update generation status", e)
        }
    }
}
