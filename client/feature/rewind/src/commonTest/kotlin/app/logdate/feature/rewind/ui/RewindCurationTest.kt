package app.logdate.feature.rewind.ui

import app.logdate.client.domain.rewind.UpdateRewindCurationUseCase
import app.logdate.client.repository.rewind.RewindRepository
import app.logdate.shared.model.Rewind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

class RewindCurationTest {
    @Test
    fun hideUnhideAndClosingNoteForwardToRepository() =
        runTest {
            val repository = RecordingCurationRepository()
            val useCase = UpdateRewindCurationUseCase(repository)
            val rewindId = Uuid.parse("00000000-0000-0000-0000-000000000301")
            val sourceId = Uuid.parse("00000000-0000-0000-0000-000000000302")

            useCase.hide(rewindId, sourceId)
            useCase.unhide(rewindId, sourceId)
            useCase.saveClosingNote(rewindId, "Kept the notes from the coast trip.")
            useCase.saveClosingNote(rewindId, "")

            assertEquals(listOf(rewindId to sourceId), repository.hiddenCalls)
            assertEquals(listOf(rewindId to sourceId), repository.unhiddenCalls)
            assertEquals(listOf(rewindId to "Kept the notes from the coast trip."), repository.noteCalls)
            assertEquals(listOf(rewindId), repository.clearedNoteCalls)
        }
}

private class RecordingCurationRepository : RewindRepository {
    val hiddenCalls = mutableListOf<Pair<Uuid, Uuid>>()
    val unhiddenCalls = mutableListOf<Pair<Uuid, Uuid>>()
    val noteCalls = mutableListOf<Pair<Uuid, String>>()
    val clearedNoteCalls = mutableListOf<Uuid>()

    override fun getAllRewinds(): Flow<List<Rewind>> = emptyFlow()

    override fun getRewind(uid: Uuid): Flow<Rewind?> = emptyFlow()

    override fun getRewindBetween(
        start: Instant,
        end: Instant,
    ): Flow<Rewind?> = emptyFlow()

    override suspend fun isRewindAvailable(
        start: Instant,
        end: Instant,
    ): Boolean = false

    @Deprecated("Use GenerateBasicRewindUseCase instead")
    override suspend fun createRewind(
        start: Instant,
        end: Instant,
    ): Rewind = error("unused")

    override suspend fun saveRewind(rewind: Rewind) = Unit

    override suspend fun deleteRewind(uid: Uuid) = Unit

    override fun getRewindsInRange(
        start: Instant,
        end: Instant,
    ): Flow<List<Rewind>> = emptyFlow()

    override suspend fun markAsViewed(uid: Uuid) = Unit

    override suspend fun tagAsMilestone(
        uid: Uuid,
        signal: String,
    ) = Unit

    override suspend fun hideContentFromRewind(
        rewindId: Uuid,
        sourceId: Uuid,
    ) {
        hiddenCalls += rewindId to sourceId
    }

    override suspend fun unhideContentFromRewind(
        rewindId: Uuid,
        sourceId: Uuid,
    ) {
        unhiddenCalls += rewindId to sourceId
    }

    override suspend fun saveClosingNote(
        rewindId: Uuid,
        note: String,
    ) {
        noteCalls += rewindId to note
    }

    override suspend fun clearClosingNote(rewindId: Uuid) {
        clearedNoteCalls += rewindId
    }
}
