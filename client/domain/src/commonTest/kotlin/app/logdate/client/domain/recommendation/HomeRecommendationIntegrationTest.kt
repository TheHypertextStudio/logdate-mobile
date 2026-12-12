package app.logdate.client.domain.recommendation

import app.logdate.client.datastore.KeyValueStorage
import app.logdate.client.domain.events.ObserveUpcomingEventsUseCase
import app.logdate.client.domain.notes.HasNotesForTodayUseCase
import app.logdate.client.domain.notes.drafts.FetchMostRecentDraftUseCase
import app.logdate.client.domain.places.PlaceResolutionCache
import app.logdate.client.domain.places.ResolveLocationToPlaceUseCase
import app.logdate.client.location.places.UnavailableExternalPlacesProvider
import app.logdate.client.location.places.UnavailableReverseGeocodingProvider
import app.logdate.client.repository.journals.EntryDraft
import app.logdate.client.repository.journals.EntryDraftRepository
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.places.UserPlacesRepository
import app.logdate.shared.model.Place
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Integration tests for the home recommendation pipeline.
 *
 * These tests exercise the full chain from raw repositories through [HasNotesForTodayUseCase]
 * and [FetchMostRecentDraftUseCase] into [GetHomeRecommendationUseCase], verifying that
 * the real UseCases produce the correct [HomeRecommendation] under each combination of
 * underlying data states.
 */
class HomeRecommendationIntegrationTest {
    // Reactive state flows that allow tests to push data changes mid-test
    private val notesFlow = MutableStateFlow(emptyList<JournalNote>())
    private val draftsFlow = MutableStateFlow(emptyList<EntryDraft>())
    private val notesRepository = ReactiveNotesRepository(notesFlow)
    private val resolveLocationToPlaceUseCase =
        ResolveLocationToPlaceUseCase(
            userPlacesRepository = EmptyUserPlacesRepository(),
            externalPlacesProvider = UnavailableExternalPlacesProvider(),
            reverseGeocodingProvider = UnavailableReverseGeocodingProvider(),
        )

    private val useCase =
        GetHomeRecommendationUseCase(
            hasNotesForToday = HasNotesForTodayUseCase(notesRepository),
            fetchMostRecentDraft = FetchMostRecentDraftUseCase(ReactiveDraftRepository(draftsFlow)),
            getMemoryRecall = GetMemoryRecallUseCase(notesRepository),
            observeUpcomingEvents = ObserveUpcomingEventsUseCase(StubEventRepository),
            eventRepository = StubEventRepository,
            clientLocationProvider = TestLocationProvider,
            placeResolutionCache = PlaceResolutionCache(resolveLocationToPlaceUseCase),
            memoriesSettingsRepository = DefaultMemoriesSettingsRepository(MockKeyValueStorage()),
        )

    @Test
    fun `fresh user sees EmptyDay recommendation`() =
        runTest {
            val result = useCase().first()
            assertIs<HomeRecommendation.EmptyDay>(result)
        }

    @Test
    fun `recommendation becomes None after user adds first note`() =
        runTest {
            notesFlow.value = listOf(textNote())

            val result = useCase().first()
            assertIs<HomeRecommendation.None>(result)
        }

    @Test
    fun `recommendation shows CompleteYourDraft when draft exists`() =
        runTest {
            draftsFlow.value = listOf(draftWithText("Hello world"))

            val result = useCase().first()
            assertIs<HomeRecommendation.CompleteYourDraft>(result)
        }

    @Test
    fun `draft recommendation appears even after user has added notes today`() =
        runTest {
            notesFlow.value = listOf(textNote())
            draftsFlow.value = listOf(draftWithText("Unfinished"))

            val result = useCase().first()
            assertIs<HomeRecommendation.CompleteYourDraft>(result)
        }

    @Test
    fun `recommendation transitions correctly across lifecycle states`() =
        runTest {
            val emissions = mutableListOf<HomeRecommendation>()
            val job = launch { useCase().collect { emissions.add(it) } }

            // State 1: no notes, no draft → EmptyDay
            delay(50)
            assertIs<HomeRecommendation.EmptyDay>(emissions.last())

            // State 2: draft created → CompleteYourDraft
            draftsFlow.value = listOf(draftWithText("Started"))
            delay(50)
            assertIs<HomeRecommendation.CompleteYourDraft>(emissions.last())

            // State 3: draft removed, still no notes → EmptyDay
            draftsFlow.value = emptyList()
            delay(50)
            assertIs<HomeRecommendation.EmptyDay>(emissions.last())

            // State 4: note added → None
            notesFlow.value = listOf(textNote())
            delay(50)
            assertIs<HomeRecommendation.None>(emissions.last())

            // State 5: new draft created on same day → CompleteYourDraft again
            draftsFlow.value = listOf(draftWithText("New draft"))
            delay(50)
            assertIs<HomeRecommendation.CompleteYourDraft>(emissions.last())

            job.cancel()
        }

    // --- Helpers ---

    private fun textNote(): JournalNote.Text {
        val now = Clock.System.now()
        return JournalNote.Text(
            uid = Uuid.random(),
            content = "A note",
            creationTimestamp = now,
            lastUpdated = now,
        )
    }

    private fun draftWithText(content: String): EntryDraft {
        val now = Clock.System.now()
        return EntryDraft(
            id = Uuid.random(),
            notes =
                listOf(
                    JournalNote.Text(
                        uid = Uuid.random(),
                        content = content,
                        creationTimestamp = now,
                        lastUpdated = now,
                    ),
                ),
            createdAt = now,
            updatedAt = now,
        )
    }

    // --- Reactive test doubles ---

    private class ReactiveNotesRepository(
        private val notesFlow: MutableStateFlow<List<JournalNote>>,
    ) : JournalNotesRepository {
        override fun observeNotesInRange(
            start: Instant,
            end: Instant,
        ): Flow<List<JournalNote>> = notesFlow

        override val allNotesObserved: Flow<List<JournalNote>> = notesFlow

        override fun observeNotesInJournal(journalId: Uuid) = notesFlow

        override fun observeNotesPage(
            pageSize: Int,
            offset: Int,
        ) = notesFlow

        override fun observeNotesStream(pageSize: Int) = notesFlow

        override fun observeRecentNotes(limit: Int) = notesFlow

        override suspend fun getNoteById(noteId: Uuid): JournalNote? = null

        override suspend fun create(note: JournalNote): Uuid = note.uid

        override suspend fun create(
            note: JournalNote,
            journalId: Uuid,
        ) = Unit

        override suspend fun remove(note: JournalNote) = Unit

        override suspend fun removeById(noteId: Uuid) = Unit

        override suspend fun removeFromJournal(
            noteId: Uuid,
            journalId: Uuid,
        ) = Unit

        override suspend fun getAllJournalNoteLinks(): List<Pair<Uuid, Uuid>> = emptyList()
    }

    private class ReactiveDraftRepository(
        private val draftsFlow: MutableStateFlow<List<EntryDraft>>,
    ) : EntryDraftRepository {
        override fun getDrafts(): Flow<List<EntryDraft>> = draftsFlow

        override fun getDraft(uid: Uuid): Flow<Result<EntryDraft>> = throw UnsupportedOperationException()

        override suspend fun createDraft(notes: List<JournalNote>): Uuid = Uuid.random()

        override suspend fun updateDraft(
            uid: Uuid,
            notes: List<JournalNote>,
        ): Uuid = uid

        override suspend fun setPendingMedia(
            uid: Uuid,
            pendingMedia: List<app.logdate.client.repository.journals.PendingMediaRecord>,
        ) = Unit

        override suspend fun deleteDraft(uid: Uuid) = Unit

        override suspend fun deleteAllDrafts() = Unit

        override suspend fun deleteExpiredDrafts(maxAge: Duration): Int = 0
    }

    private class EmptyUserPlacesRepository : UserPlacesRepository {
        override suspend fun getAllPlaces(): List<Place> = emptyList()

        override fun observeAllPlaces(): Flow<List<Place>> = flowOf(emptyList())

        override suspend fun getPlacesNear(
            latitude: Double,
            longitude: Double,
            radiusMeters: Double,
        ): List<Place> = emptyList()

        override suspend fun getPlaceById(placeId: String): Place? = null

        override suspend fun createPlace(place: Place): Result<Place> = Result.success(place)

        override suspend fun updatePlace(place: Place): Result<Place> = Result.success(place)

        override suspend fun deletePlace(placeId: String): Result<Unit> = Result.success(Unit)

        override suspend fun searchPlaces(query: String): List<Place> = emptyList()
    }

    private class MockKeyValueStorage : KeyValueStorage {
        private val store = mutableMapOf<String, Any?>()
        private val stringFlows = mutableMapOf<String, MutableStateFlow<String?>>()
        private val booleanFlows = mutableMapOf<String, MutableStateFlow<Boolean>>()
        private val intFlows = mutableMapOf<String, MutableStateFlow<Int>>()
        private val longFlows = mutableMapOf<String, MutableStateFlow<Long>>()
        private val floatFlows = mutableMapOf<String, MutableStateFlow<Float>>()

        override suspend fun getString(key: String): String? = store[key] as? String

        override suspend fun getBoolean(
            key: String,
            defaultValue: Boolean,
        ): Boolean = store[key] as? Boolean ?: defaultValue

        override suspend fun putString(
            key: String,
            value: String,
        ) {
            store[key] = value
            stringFlows.getOrPut(key) { MutableStateFlow(value) }.value = value
        }

        override suspend fun putBoolean(
            key: String,
            value: Boolean,
        ) {
            store[key] = value
            booleanFlows.getOrPut(key) { MutableStateFlow(value) }.value = value
        }

        override suspend fun getInt(
            key: String,
            defaultValue: Int,
        ): Int = store[key] as? Int ?: defaultValue

        override suspend fun putInt(
            key: String,
            value: Int,
        ) {
            store[key] = value
            intFlows.getOrPut(key) { MutableStateFlow(value) }.value = value
        }

        override suspend fun getLong(
            key: String,
            defaultValue: Long,
        ): Long = store[key] as? Long ?: defaultValue

        override suspend fun putLong(
            key: String,
            value: Long,
        ) {
            store[key] = value
            longFlows.getOrPut(key) { MutableStateFlow(value) }.value = value
        }

        override suspend fun getFloat(
            key: String,
            defaultValue: Float,
        ): Float = store[key] as? Float ?: defaultValue

        override suspend fun putFloat(
            key: String,
            value: Float,
        ) {
            store[key] = value
            floatFlows.getOrPut(key) { MutableStateFlow(value) }.value = value
        }

        override suspend fun remove(key: String) {
            store.remove(key)
            stringFlows.remove(key)
            booleanFlows.remove(key)
            intFlows.remove(key)
            longFlows.remove(key)
            floatFlows.remove(key)
        }

        override suspend fun contains(key: String): Boolean = store.containsKey(key)

        override suspend fun clear() {
            store.clear()
            stringFlows.clear()
            booleanFlows.clear()
            intFlows.clear()
            longFlows.clear()
            floatFlows.clear()
        }

        override fun observeString(key: String): Flow<String?> =
            stringFlows.getOrPut(key) { MutableStateFlow(store[key] as? String) }

        override fun observeBoolean(
            key: String,
            defaultValue: Boolean,
        ): Flow<Boolean> =
            booleanFlows.getOrPut(key) {
                MutableStateFlow(store[key] as? Boolean ?: defaultValue)
            }

        override fun observeInt(
            key: String,
            defaultValue: Int,
        ): Flow<Int> =
            intFlows.getOrPut(key) {
                MutableStateFlow(store[key] as? Int ?: defaultValue)
            }

        override fun observeLong(
            key: String,
            defaultValue: Long,
        ): Flow<Long> =
            longFlows.getOrPut(key) {
                MutableStateFlow(store[key] as? Long ?: defaultValue)
            }

        override fun observeFloat(
            key: String,
            defaultValue: Float,
        ): Flow<Float> =
            floatFlows.getOrPut(key) {
                MutableStateFlow(store[key] as? Float ?: defaultValue)
            }
    }
}
