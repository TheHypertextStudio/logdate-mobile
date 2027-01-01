package app.logdate.feature.library.ui

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.client.repository.media.ExifMetadata
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.client.stickerkit.BakeFormat
import app.logdate.client.stickerkit.BakedSticker
import app.logdate.client.stickerkit.StickerBaker
import app.logdate.feature.library.fakes.FakeJournalNotesRepository
import app.logdate.feature.library.fakes.FakeTranscriptionRepository
import app.logdate.feature.library.fakes.fakeCanvas
import app.logdate.feature.library.fakes.fakeLibraryContents
import app.logdate.feature.library.fakes.fakeSticker
import app.logdate.feature.library.ui.arrange.LibraryKind
import app.logdate.feature.library.ui.arrange.LibraryOrder
import app.logdate.feature.library.ui.detail.MediaDetailUiState
import app.logdate.feature.library.ui.detail.MediaDetailViewModel
import app.logdate.feature.library.ui.detail.StickerFiles
import app.logdate.shared.model.HandwritingDocument
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Tests paging, grid selection, sticker handling, and sharing for [MediaDetailViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaDetailNavigationAndShareTest : MediaDetailTestBase() {
    @Test
    fun `moving between items reuses the loaded library`() =
        runTest(testDispatcher) {
            val (firstMediaId, _) = twoImages()
            val viewModel =
                MediaDetailViewModel(
                    firstMediaId,
                    FakeJournalNotesRepository(emptyList()),
                    contentRepository,
                    indexedMediaRepository,
                    resolveLocationUseCase,
                    remoteDisplayManager,
                    FakeTranscriptionRepository(),
                    sharing,
                    workContext = testDispatcher,
                )
            val stateJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()
            val loadedItems = viewModel.viewerState.value.mediaItems

            viewModel.selectMedia(0)
            advanceUntilIdle()
            viewModel.selectMedia(1)
            advanceUntilIdle()

            assertSame(loadedItems, viewModel.viewerState.value.mediaItems)
            assertEquals(1, viewModel.viewerState.value.currentIndex)
            stateJob.cancel()
        }

    @Test
    fun `moving on while details still load shows the newly selected item`() =
        runTest(testDispatcher) {
            val (firstMediaId, secondMediaId) = twoImages()
            val slowFirstDetails =
                object : IndexedMediaRepository by indexedMediaRepository {
                    override suspend fun getExifMetadata(uid: Uuid): ExifMetadata? =
                        if (uid == firstMediaId) awaitCancellation() else indexedMediaRepository.getExifMetadata(uid)
                }
            val viewModel =
                MediaDetailViewModel(
                    firstMediaId,
                    FakeJournalNotesRepository(emptyList()),
                    contentRepository,
                    slowFirstDetails,
                    resolveLocationUseCase,
                    remoteDisplayManager,
                    FakeTranscriptionRepository(),
                    sharing,
                    workContext = testDispatcher,
                )
            val stateJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()
            assertIs<MediaDetailUiState.Loading>(viewModel.uiState.value)

            viewModel.selectMedia(0)
            advanceUntilIdle()

            assertEquals(secondMediaId, assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value).mediaId)
            stateJob.cancel()
        }

    @Test
    fun `an item chosen in the grid replaces the open one`() =
        runTest(testDispatcher) {
            val (firstId, secondId) = twoImages()
            val viewModel = openedAt(firstId)
            advanceUntilIdle()

            viewModel.show(secondId)
            advanceUntilIdle()

            assertEquals(secondId, viewModel.shownId.value)
            assertEquals(secondId, assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value).mediaId)
        }

    @Test
    fun `an item chosen before the library loads is the one that opens`() =
        runTest(testDispatcher) {
            val (firstId, secondId) = twoImages()
            val viewModel = openedAt(firstId)

            viewModel.show(secondId)
            advanceUntilIdle()

            assertEquals(secondId, assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value).mediaId)
        }

    @Test
    fun `the next item is the one beside it in the grid`() =
        runTest(testDispatcher) {
            val time = Instant.fromEpochMilliseconds(1710000000000)

            fun photo(
                hour: Int,
                place: String,
            ) = JournalNote.Image(
                creationTimestamp = time + hour.hours,
                lastUpdated = time,
                mediaRef = "$place-$hour",
                location = NoteLocation(place = NotePlace(Uuid.random(), place)),
            )
            val photos = listOf(photo(0, "Beach"), photo(1, "Home"), photo(2, "Beach"))
            val page = JournalNote.Handwriting(creationTimestamp = time, lastUpdated = time, document = HandwritingDocument())
            val notes = FakeJournalNotesRepository(photos + page)
            val grid = fakeLibraryContents(notes)
            grid.arrangement.arrangeBy(LibraryOrder.Place)
            grid.arrangement.show(LibraryKind.Photo)
            val viewModel = openedAt(photos[2].uid, notes, grid)
            advanceUntilIdle()

            assertEquals(
                listOf(photos[2], photos[0], photos[1]).map { it.uid },
                viewModel.viewerState.value.mediaItems
                    .map { it.uid },
            )

            // The grid no longer has this one, so it is found among everything.
            viewModel.show(page.uid)
            advanceUntilIdle()
            assertEquals(page.uid, assertIs<MediaDetailUiState.HandwritingContent>(viewModel.uiState.value).mediaId)
            assertEquals(4, viewModel.viewerState.value.totalItems)
        }

    @Test
    fun `paging goes past postcards and carousels`() =
        runTest(testDispatcher) {
            val time = Instant.fromEpochMilliseconds(1710000000000)
            val photos =
                listOf(0, 2).map { hour ->
                    JournalNote.Image(creationTimestamp = time + hour.hours, lastUpdated = time, mediaRef = "photo-$hour")
                }
            val notes = FakeJournalNotesRepository(photos)
            val grid = fakeLibraryContents(notes, canvases = flowOf(listOf(fakeCanvas(time + 1.hours))))
            val viewModel = openedAt(photos[1].uid, notes, grid)
            advanceUntilIdle()

            assertEquals(
                listOf(photos[1], photos[0]).map { it.uid },
                viewModel.viewerState.value.mediaItems
                    .map { it.uid },
            )
        }

    @Test
    fun `a sticker opens and leads to its photo even while the grid shows only stickers`() =
        runTest(testDispatcher) {
            val time = Instant.fromEpochMilliseconds(1710000000000)
            val photo =
                JournalNote.Image(
                    creationTimestamp = time,
                    lastUpdated = time,
                    mediaRef = "photo",
                    location = NoteLocation(place = NotePlace(Uuid.random(), "Beach")),
                )
            val sticker = fakeSticker(time + 1.hours, photoUri = "photo", noteId = photo.uid)
            val notes = FakeJournalNotesRepository(listOf(photo))
            val grid = fakeLibraryContents(notes, stickers = flowOf(listOf(sticker)))
            grid.arrangement.show(LibraryKind.Sticker)
            val viewModel = openedAt(sticker.id, notes, grid)
            advanceUntilIdle()

            val open = assertIs<MediaDetailUiState.StickerContent>(viewModel.uiState.value)
            assertEquals("Beach", open.locationDisplayName)
            assertEquals(1, viewModel.viewerState.value.totalItems)

            viewModel.show(assertNotNull(open.source).id)
            advanceUntilIdle()
            assertEquals(photo.uid, assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value).mediaId)
        }

    @Test
    fun `a sticker whose photo is gone still opens`() =
        runTest(testDispatcher) {
            val sticker = fakeSticker(Instant.fromEpochMilliseconds(1710000000000), photoUri = "gone", noteId = Uuid.random())
            val notes = FakeJournalNotesRepository()
            val viewModel = openedAt(sticker.id, notes, fakeLibraryContents(notes, stickers = flowOf(listOf(sticker))))
            advanceUntilIdle()

            assertNull(assertIs<MediaDetailUiState.StickerContent>(viewModel.uiState.value).source)
        }

    @Test
    fun `a sticker that can't be made into a picture is not shared`() =
        runTest(testDispatcher) {
            val sticker = fakeSticker(Instant.fromEpochMilliseconds(1710000000000))
            val notes = FakeJournalNotesRepository()
            val unreadable =
                object : StickerBaker {
                    override suspend fun bake(
                        artwork: StickerArtwork,
                        style: StickerStyle,
                        sizePx: Int,
                        format: BakeFormat,
                    ): BakedSticker? = null
                }
            val files = StickerFiles(unreadable, NoPictures)
            val viewModel = openedAt(sticker.id, notes, fakeLibraryContents(notes, stickers = flowOf(listOf(sticker))), files)

            viewModel.shareSticker(sticker)
            advanceUntilIdle()

            assertTrue(viewModel.shareFailed.value)
            assertEquals(emptyList(), sharing.shared)
        }

    @Test
    fun `share hands over the open file`() =
        runTest(testDispatcher) {
            val viewModel = openedAt(twoImages().first)

            viewModel.share("content://media/first")

            assertEquals(listOf("content://media/first"), sharing.shared)
            assertFalse(viewModel.shareFailed.value)
        }

    @Test
    fun `a share that fails is reported until the next one`() =
        runTest(testDispatcher) {
            val viewModel = openedAt(twoImages().first)
            sharing.failure = IllegalStateException("No app can take it")
            viewModel.share("content://media/first")
            assertTrue(viewModel.shareFailed.value)

            sharing.failure = null
            viewModel.share("content://media/first")
            assertFalse(viewModel.shareFailed.value)
        }
}
