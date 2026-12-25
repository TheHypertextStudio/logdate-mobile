package app.logdate.feature.library.ui

import app.logdate.client.datastore.LogdatePreferencesDataSource
import app.logdate.client.media.MediaSizeReader
import app.logdate.client.media.MediaSizes
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.client.repository.media.MediaPixelSize
import app.logdate.feature.library.fakes.FakeIndexedMediaRepository
import app.logdate.feature.library.fakes.FakeJournalNotesRepository
import app.logdate.feature.library.fakes.FakeMediaSizeReader
import app.logdate.feature.library.fakes.InMemoryPreferences
import app.logdate.feature.library.fakes.fakeLibraryContents
import app.logdate.feature.library.ui.arrange.HandwrittenPages
import app.logdate.feature.library.ui.arrange.LibraryKind
import app.logdate.feature.library.ui.arrange.LibraryMenuState
import app.logdate.feature.library.ui.arrange.LibraryOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.YearMonth
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Unit tests for [LibraryViewModel].
 *
 * Tests the logic for aggregating and grouping indexed media and journal notes
 * into the library view, ensuring that items are correctly prioritized,
 * grouped by date, and categorized by media type.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state is loading`() =
        runTest(testDispatcher) {
            val notesRepository = FakeJournalNotesRepository()
            val repository = FakeIndexedMediaRepository()
            val viewModel = libraryViewModel(notesRepository, repository)
            assertEquals(LibraryUiState.Loading, viewModel.uiState.value)
        }

    @Test
    fun `grid items name the note a photo belongs to`() =
        runTest(testDispatcher) {
            val timestamp = Instant.parse("2024-03-09T00:00:00Z")
            val note = JournalNote.Image(creationTimestamp = timestamp, lastUpdated = timestamp, mediaRef = "file:///lake.jpg")
            val viewModel = libraryViewModel(FakeJournalNotesRepository(listOf(note)), FakeIndexedMediaRepository(emptyList()))

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            val item =
                assertIs<LibraryUiState.Content>(viewModel.uiState.value)
                    .groups
                    .single()
                    .items
                    .single()
            assertEquals(note.uid, item.noteIds.firstOrNull())
            collectJob.cancel()
        }

    @Test
    fun `empty repository produces empty state`() =
        runTest(testDispatcher) {
            val notesRepository = FakeJournalNotesRepository(emptyList())
            val repository = FakeIndexedMediaRepository(emptyList())
            val viewModel = libraryViewModel(notesRepository, repository)

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertIs<LibraryUiState.Empty>(viewModel.uiState.value)
            collectJob.cancel()
        }

    @Test
    fun `repository failure produces a retryable error rather than an empty library`() =
        runTest(testDispatcher) {
            val failingRepository =
                object : IndexedMediaRepository by FakeIndexedMediaRepository() {
                    override fun observeAllMedia() = flow<List<IndexedMedia>> { error("database unavailable") }
                }
            val viewModel = libraryViewModel(FakeJournalNotesRepository(), failingRepository)

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertIs<LibraryUiState.Error>(viewModel.uiState.value)
            collectJob.cancel()
        }

    @Test
    fun `retry reopens the library after a transient repository failure`() =
        runTest(testDispatcher) {
            var failing = true
            val media =
                listOf(
                    IndexedMedia.Image(
                        uid = Uuid.random(),
                        uri = "file:///restored.jpg",
                        timestamp = Instant.parse("2024-03-09T00:00:00Z"),
                    ),
                )
            val repository =
                object : IndexedMediaRepository by FakeIndexedMediaRepository() {
                    override fun observeAllMedia() =
                        if (failing) flow<List<IndexedMedia>> { error("database unavailable") } else flowOf(media)
                }
            val viewModel = libraryViewModel(FakeJournalNotesRepository(), repository)
            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()
            assertIs<LibraryUiState.Error>(viewModel.uiState.value)

            failing = false
            viewModel.retry()
            advanceUntilIdle()

            assertEquals(1, assertIs<LibraryUiState.Content>(viewModel.uiState.value).totalCount)
            collectJob.cancel()
        }

    @Test
    fun `indexed media produces content state`() =
        runTest(testDispatcher) {
            val media =
                listOf(
                    IndexedMedia.Image(
                        uid = Uuid.random(),
                        uri = "content://media/external/images/1",
                        timestamp = Instant.fromEpochMilliseconds(1710000000000),
                    ),
                    IndexedMedia.Video(
                        uid = Uuid.random(),
                        uri = "content://media/external/video/1",
                        timestamp = Instant.fromEpochMilliseconds(1710100000000),
                        duration = 3.seconds,
                    ),
                )
            val repository = FakeIndexedMediaRepository(media)
            val viewModel = libraryViewModel(FakeJournalNotesRepository(emptyList()), repository)

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertIs<LibraryUiState.Content>(state)
            assertEquals(2, state.totalCount)
            assertEquals(1, state.groups.size)
            assertEquals(2, state.groups[0].items.size)
            collectJob.cancel()
        }

    @Test
    fun `note only media still appears when indexed store is empty`() =
        runTest(testDispatcher) {
            val notes =
                listOf(
                    JournalNote.Image(
                        uid = Uuid.random(),
                        creationTimestamp = Instant.fromEpochMilliseconds(1710000000000),
                        lastUpdated = Instant.fromEpochMilliseconds(1710000000000),
                        mediaRef = "content://media/external/images/note-only",
                    ),
                )
            val viewModel =
                libraryViewModel(
                    FakeJournalNotesRepository(notes),
                    FakeIndexedMediaRepository(emptyList()),
                )

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertIs<LibraryUiState.Content>(state)
            val firstGroup = state.groups.first()
            val firstItem = firstGroup.items.first()
            assertEquals(1, state.totalCount)
            assertEquals(
                "content://media/external/images/note-only",
                firstItem.uri,
            )
            collectJob.cancel()
        }

    @Test
    fun `indexed media preferred over duplicate note uri`() =
        runTest(testDispatcher) {
            val sharedUri = "content://media/external/images/shared"
            val indexedId = Uuid.random()
            val notes =
                listOf(
                    JournalNote.Image(
                        uid = Uuid.random(),
                        creationTimestamp = Instant.fromEpochMilliseconds(1710000000000),
                        lastUpdated = Instant.fromEpochMilliseconds(1710000000000),
                        mediaRef = sharedUri,
                    ),
                )
            val indexedMedia =
                listOf(
                    IndexedMedia.Image(
                        uid = indexedId,
                        uri = sharedUri,
                        timestamp = Instant.fromEpochMilliseconds(1710100000000),
                    ),
                )
            val viewModel =
                libraryViewModel(
                    FakeJournalNotesRepository(notes),
                    FakeIndexedMediaRepository(indexedMedia),
                )

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertIs<LibraryUiState.Content>(state)
            val firstGroup = state.groups.first()
            val firstItem = firstGroup.items.first()
            assertEquals(1, state.totalCount)
            assertEquals(
                indexedId,
                firstItem.uid,
            )
            collectJob.cancel()
        }

    @Test
    fun `media grouped by month`() =
        runTest(testDispatcher) {
            val media =
                listOf(
                    IndexedMedia.Image(
                        uid = Uuid.random(),
                        uri = "content://media/external/images/1",
                        timestamp = Instant.fromEpochMilliseconds(1710000000000), // March 2024
                    ),
                    IndexedMedia.Image(
                        uid = Uuid.random(),
                        uri = "content://media/external/images/2",
                        timestamp = Instant.parse("2024-01-15T12:00:00Z"), // January 2024 in every timezone
                    ),
                )
            val repository = FakeIndexedMediaRepository(media)
            val viewModel = libraryViewModel(FakeJournalNotesRepository(emptyList()), repository)

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertIs<LibraryUiState.Content>(state)
            assertEquals(
                listOf(YearMonth(2024, 3), YearMonth(2024, 1)).map(LibraryGroupTitle::Month),
                state.groups.map { it.title },
            )
            collectJob.cancel()
        }

    @Test
    fun `video items marked as video`() =
        runTest(testDispatcher) {
            val media =
                listOf(
                    IndexedMedia.Video(
                        uid = Uuid.random(),
                        uri = "content://media/external/video/1",
                        timestamp = Instant.fromEpochMilliseconds(1710000000000),
                        duration = 5.seconds,
                    ),
                )
            val repository = FakeIndexedMediaRepository(media)
            val viewModel = libraryViewModel(FakeJournalNotesRepository(emptyList()), repository)

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertIs<LibraryUiState.Content>(state)
            assertEquals(true, state.groups[0].items[0].isVideo)
            collectJob.cancel()
        }

    @Test
    fun `audio notes appear as playable audio items`() =
        runTest(testDispatcher) {
            val noteId = Uuid.random()
            val notes =
                listOf(
                    JournalNote.Audio(
                        uid = noteId,
                        creationTimestamp = Instant.fromEpochMilliseconds(1710000000000),
                        lastUpdated = Instant.fromEpochMilliseconds(1710000000000),
                        mediaRef = "file:///recording.m4a",
                        durationMs = 12_500,
                    ),
                )
            val viewModel =
                libraryViewModel(
                    FakeJournalNotesRepository(notes),
                    FakeIndexedMediaRepository(emptyList()),
                )

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            val state = assertIs<LibraryUiState.Content>(viewModel.uiState.value)
            val item =
                state.groups
                    .single()
                    .items
                    .single()
            assertEquals(noteId, item.uid)
            assertEquals(true, item.isAudio)
            assertEquals(false, item.isVideo)
            assertEquals(12_500, item.durationMs)
            collectJob.cancel()
        }

    @Test
    fun `a photo keeps the shape its file has and the size is saved so it is read once`() =
        runTest(testDispatcher) {
            val photo = photo("tall")
            val repository = FakeIndexedMediaRepository(listOf(photo))
            val reader = FakeMediaSizeReader(mapOf(photo.uri to MediaPixelSize(3000, 4000)))

            assertEquals(listOf<Float?>(0.75f), shownShapes(libraryViewModel(FakeJournalNotesRepository(), repository, reader)))
            assertEquals(listOf<Float?>(0.75f), shownShapes(libraryViewModel(FakeJournalNotesRepository(), repository, reader)))

            assertEquals(listOf(photo.uri), reader.opened)
        }

    @Test
    fun `media that is only in an entry keeps its shape too`() =
        runTest(testDispatcher) {
            val note =
                JournalNote.Image(
                    uid = Uuid.random(),
                    creationTimestamp = Instant.fromEpochMilliseconds(1710000000000),
                    lastUpdated = Instant.fromEpochMilliseconds(1710000000000),
                    mediaRef = "content://media/external/images/note-only",
                )
            val reader = FakeMediaSizeReader(mapOf(note.mediaRef to MediaPixelSize(1600, 900)))

            val shapes = shownShapes(libraryViewModel(FakeJournalNotesRepository(listOf(note)), FakeIndexedMediaRepository(), reader))

            assertEquals(listOf<Float?>(16f / 9f), shapes)
        }

    @Test
    fun `a file that can not be read still shows and is not opened again and again`() =
        runTest(testDispatcher) {
            val broken = photo("broken")
            val repository = FakeIndexedMediaRepository(listOf(broken))
            val reader = FakeMediaSizeReader(emptyMap())
            val viewModel = libraryViewModel(FakeJournalNotesRepository(), repository, reader)
            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            repository.setMedia(listOf(broken, photo("another")))
            advanceUntilIdle()

            assertEquals(2, assertIs<LibraryUiState.Content>(viewModel.uiState.value).totalCount)
            assertEquals(1, reader.opened.count { it == broken.uri })
            collectJob.cancel()
        }

    @Test
    fun `the library opens with the photos at the top already in shape`() =
        runTest(testDispatcher) {
            val photos = List(100) { photo("$it") }
            val reader = FakeMediaSizeReader(photos.associate { it.uri to MediaPixelSize(3000, 4000) }, delayMillis = 1)
            val viewModel = libraryViewModel(FakeJournalNotesRepository(), FakeIndexedMediaRepository(photos), reader)
            val shown = mutableListOf<LibraryUiState.Content>()
            val collectJob = launch { viewModel.uiState.collect { if (it is LibraryUiState.Content) shown += it } }
            advanceUntilIdle()

            assertTrue(
                shown
                    .first()
                    .items()
                    .take(60)
                    .all { it.shape == 0.75f },
            )
            assertTrue(shown.last().items().all { it.shape == 0.75f })
            collectJob.cancel()
        }

    @Test
    fun `a slow file does not hold the library back`() =
        runTest(testDispatcher) {
            val slow = photo("slow")
            val reader = FakeMediaSizeReader(mapOf(slow.uri to MediaPixelSize(3000, 4000)), delayMillis = 60_000)
            val viewModel = libraryViewModel(FakeJournalNotesRepository(), FakeIndexedMediaRepository(listOf(slow)), reader)
            val collectJob = launch { viewModel.uiState.collect {} }

            advanceTimeBy(1_000)
            assertEquals(listOf<Float?>(null), assertIs<LibraryUiState.Content>(viewModel.uiState.value).items().map { it.shape })

            advanceUntilIdle()
            assertEquals(listOf<Float?>(0.75f), assertIs<LibraryUiState.Content>(viewModel.uiState.value).items().map { it.shape })
            collectJob.cancel()
        }

    @Test
    fun `a library that keeps changing does not open the same files over and over`() =
        runTest(testDispatcher) {
            val photos = List(300) { photo("$it") }
            val repository = FakeIndexedMediaRepository(photos)
            val reader = FakeMediaSizeReader(photos.associate { it.uri to MediaPixelSize(3000, 4000) }, delayMillis = 100)
            val viewModel = libraryViewModel(FakeJournalNotesRepository(), repository, reader)
            val collectJob = launch { viewModel.uiState.collect {} }

            repeat(CHANGES) { change ->
                advanceTimeBy(1_000)
                repository.setMedia(repository.observeAllMedia().first() + photo("new $change"))
            }
            advanceUntilIdle()

            val opens = photos.map { photo -> reader.opened.count { it == photo.uri } }
            // Each change can stop the few files being read at that moment.
            assertTrue(opens.sum() <= photos.size + CHANGES * 4, "Opened ${photos.size} files ${opens.sum()} times")
            assertTrue(assertIs<LibraryUiState.Content>(viewModel.uiState.value).items().count { it.shape == 0.75f } == photos.size)
            collectJob.cancel()
        }

    @Test
    fun `sizes that can not be saved still shape the photos`() =
        runTest(testDispatcher) {
            val photo = photo("tall")
            val repository =
                object : IndexedMediaRepository by FakeIndexedMediaRepository(listOf(photo)) {
                    override suspend fun saveSizes(sizes: Map<Uuid, MediaPixelSize>): Unit = error("disk full")
                }
            val reader = FakeMediaSizeReader(mapOf(photo.uri to MediaPixelSize(3000, 4000)))

            assertEquals(listOf<Float?>(0.75f), shownShapes(libraryViewModel(FakeJournalNotesRepository(), repository, reader)))
        }

    @Test
    fun `the chosen photo size is kept for next time`() =
        runTest(testDispatcher) {
            val first = libraryViewModel(FakeJournalNotesRepository(), FakeIndexedMediaRepository())
            assertEquals(LibraryPhotoSize.Medium, first.photoSize.value)

            first.setPhotoSize(LibraryPhotoSize.Large)
            advanceUntilIdle()

            assertEquals(LibraryPhotoSize.Large, first.photoSize.value)
            assertEquals(
                LibraryPhotoSize.Large,
                libraryViewModel(FakeJournalNotesRepository(), FakeIndexedMediaRepository()).photoSize.value,
            )
        }

    @Test
    fun `photos shrink during a fast scroll until that is turned off`() =
        runTest(testDispatcher) {
            val viewModel = libraryViewModel(FakeJournalNotesRepository(), FakeIndexedMediaRepository())
            val collectJob = launch { viewModel.shrinksWhenFast.collect {} }
            advanceUntilIdle()
            assertEquals(true, viewModel.shrinksWhenFast.value)

            preferences.setLibraryShrinksWhenFast(false)
            advanceUntilIdle()

            assertEquals(false, viewModel.shrinksWhenFast.value)
            collectJob.cancel()
        }

    @Test
    fun `the order is kept for next time and the kind is not`() =
        runTest(testDispatcher) {
            val home = NoteLocation(place = NotePlace(Uuid.random(), "Home"))
            val time = Instant.fromEpochMilliseconds(1710000000000)
            val notes =
                FakeJournalNotesRepository(
                    listOf(
                        JournalNote.Image(creationTimestamp = time, lastUpdated = time, mediaRef = "photo", location = home),
                        JournalNote.Video(creationTimestamp = time, lastUpdated = time, mediaRef = "video"),
                    ),
                )
            val first = libraryViewModel(notes, FakeIndexedMediaRepository())
            first.arrangeBy(LibraryOrder.Place)
            first.showKind(LibraryKind.Photo)
            assertEquals(LibraryKind.Photo, shownMenus(first).kind)

            val menus = shownMenus(libraryViewModel(notes, FakeIndexedMediaRepository()))

            assertEquals(LibraryOrder.Place, menus.order)
            assertEquals(null, menus.kind)
            assertEquals(listOf(LibraryKind.Photo, LibraryKind.Video), menus.kinds)
        }

    @Test
    fun `place is not offered while nothing has one`() =
        runTest(testDispatcher) {
            val viewModel = libraryViewModel(FakeJournalNotesRepository(), FakeIndexedMediaRepository(listOf(photo("one"))))
            assertEquals(listOf(LibraryOrder.Date), shownMenus(viewModel).orders)
        }

    private fun TestScope.shownMenus(viewModel: LibraryViewModel): LibraryMenuState {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        val menus = assertIs<LibraryUiState.Content>(viewModel.uiState.value).menus
        collectJob.cancel()
        return menus
    }

    private val preferences = LogdatePreferencesDataSource(InMemoryPreferences())

    private fun libraryViewModel(
        notesRepository: JournalNotesRepository,
        indexedMediaRepository: IndexedMediaRepository,
        sizeReader: MediaSizeReader = FakeMediaSizeReader(emptyMap()),
    ) = LibraryViewModel(
        contents = fakeLibraryContents(notesRepository, indexedMediaRepository, preferences),
        handwrittenPages = HandwrittenPages(notesRepository),
        indexedMediaRepository = indexedMediaRepository,
        preferences = preferences,
        mediaSizes = MediaSizes(sizeReader),
        workContext = testDispatcher,
    )

    private fun photo(name: String) =
        IndexedMedia.Image(
            uid = Uuid.random(),
            uri = "content://media/external/images/$name",
            timestamp = Instant.fromEpochMilliseconds(1710000000000),
        )

    private fun LibraryUiState.Content.items() = groups.flatMap { it.items }

    private fun TestScope.shownShapes(viewModel: LibraryViewModel): List<Float?> {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        val shapes = assertIs<LibraryUiState.Content>(viewModel.uiState.value).items().map { it.shape }
        collectJob.cancel()
        return shapes
    }

    private companion object {
        const val CHANGES = 20
    }
}
