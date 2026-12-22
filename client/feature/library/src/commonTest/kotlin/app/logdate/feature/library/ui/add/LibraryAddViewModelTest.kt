package app.logdate.feature.library.ui.add

import androidx.lifecycle.viewModelScope
import app.logdate.client.domain.media.AddMediaOutcome
import app.logdate.client.domain.media.AddMediaProgress
import app.logdate.client.domain.media.AddMediaQueue
import app.logdate.client.domain.media.AddMediaUseCase
import app.logdate.client.media.MediaDetails
import app.logdate.client.media.MediaDetailsReader
import app.logdate.client.media.MediaKind
import app.logdate.feature.library.fakes.FakeIndexedMediaRepository
import app.logdate.feature.library.fakes.FakeJournalNotesRepository
import app.logdate.ui.common.DragContents
import app.logdate.ui.common.DroppedItem
import app.logdate.ui.common.DroppedItems
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryAddViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val july = Instant.parse("2026-07-04T18:30:00Z")
    private val takenAt = mutableMapOf<String, Instant>()
    private var copy: suspend (String) -> String = { "logdate-media:" + it.substringAfterLast('/') }

    private val queue by lazy {
        AddMediaQueue(
            AddMediaUseCase(
                notesRepository = FakeJournalNotesRepository(),
                indexedMediaRepository = FakeIndexedMediaRepository(),
                detailsReader =
                    object : MediaDetailsReader {
                        override suspend fun read(uri: String) =
                            if (uri.endsWith(".pdf")) null else MediaDetails(MediaKind.Photo, takenAt[uri] ?: july)
                    },
                copyIntoLogDate = { copy(it) },
                discardCopy = {},
            ),
            scope = CoroutineScope(dispatcher),
        )
    }
    private val viewModel by lazy { LibraryAddViewModel(queue) }
    private val state get() = viewModel.uiState.value

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `it counts up while adding and then says what was added`() =
        runTest(dispatcher) {
            val second = CompletableDeferred<Unit>()
            copy = { uri ->
                if (uri.endsWith("b")) second.await()
                "logdate-media:$uri"
            }
            viewModel.add(listOf("content://chat/a", "content://chat/b"))
            assertEquals(AddMediaProgress(2, 2), state.progress)
            assertNull(state.outcome)

            second.complete(Unit)
            assertNull(state.progress)
            assertEquals(2, assertIs<AddMediaOutcome.Finished>(state.outcome).result.added.size)
        }

    @Test
    fun `the grid goes to the newest photo that was added`() =
        runTest(dispatcher) {
            takenAt["content://chat/newer"] = Instant.parse("2026-08-01T09:00:00Z")
            viewModel.add(listOf("content://chat/a", "content://chat/newer", "content://chat/c"))

            val added = assertIs<AddMediaOutcome.Finished>(state.outcome).result.added
            assertEquals(added[1].noteId, state.itemToShow)
            viewModel.onItemShown(added[1].noteId)
            assertNull(state.itemToShow)
        }

    @Test
    fun `leaving the Library neither stops a copy nor loses what came of it`() =
        runTest(dispatcher) {
            val copying = CompletableDeferred<Unit>()
            copy = { uri ->
                copying.await()
                uri
            }
            viewModel.add(listOf("content://chat/a"))
            viewModel.viewModelScope.cancel()
            assertEquals(AddMediaProgress(1, 1), queue.state.value.progress)

            copying.complete(Unit)
            assertNull(queue.state.value.progress)
            val back = LibraryAddViewModel(queue).uiState.value
            val added = assertIs<AddMediaOutcome.Finished>(back.outcome).result.added
            assertEquals(added.single().noteId, back.itemToShow)
        }

    @Test
    fun `a drop that comes while adding waits its turn`() =
        runTest(dispatcher) {
            val first = CompletableDeferred<Unit>()
            val copied = mutableListOf<String>()
            copy = { uri ->
                if (uri.endsWith("a")) first.await()
                uri.also(copied::add)
            }
            viewModel.add(listOf("content://chat/a"))
            viewModel.add(listOf("content://chat/b"))
            assertEquals(emptyList(), copied)

            first.complete(Unit)
            assertEquals(listOf("content://chat/a", "content://chat/b"), copied)
        }

    @Test
    fun `what came of one set is still said when another was waiting`() =
        runTest(dispatcher) {
            val first = CompletableDeferred<Unit>()
            copy = { uri ->
                if (uri.endsWith("a")) first.await()
                uri
            }
            viewModel.add(listOf("content://chat/a", "content://chat/notes.pdf"))
            viewModel.add(listOf("content://chat/b"))

            first.complete(Unit)
            val result = assertIs<AddMediaOutcome.Finished>(state.outcome).result
            assertEquals(2, result.added.size)
            assertEquals(1, result.unsupported)

            viewModel.onOutcomeShown(assertIs<AddMediaOutcome.Finished>(state.outcome))
            viewModel.add(listOf("content://chat/c"))
            assertEquals(1, assertIs<AddMediaOutcome.Finished>(state.outcome).result.added.size)
        }

    @Test
    fun `another app's files stay readable until every one is copied`() =
        runTest(dispatcher) {
            val copying = CompletableDeferred<Unit>()
            copy = { uri ->
                copying.await()
                uri
            }
            var released = 0
            val files = listOf("content://chat/a", "https://example.com/a.jpg").map { DroppedItem("image/jpeg", it, null) }
            assertTrue(viewModel.addDropped(DroppedItems(files) { released++ }))
            assertEquals(AddMediaProgress(1, 1), state.progress)
            assertEquals(0, released)

            copying.complete(Unit)
            assertEquals(1, released)
        }

    @Test
    fun `a drop with no files is left alone`() {
        var released = 0
        assertFalse(viewModel.addDropped(DroppedItems(listOf(DroppedItem("text/plain", null, "Hi"))) { released++ }))
        assertEquals(1, released)
        assertEquals(LibraryAddUiState(), state)
    }

    @Test
    fun `the Library takes files from other apps and not text or its own photos`() {
        assertTrue(DragContents(listOf("image/jpeg")).belongsInLibrary())
        assertTrue(DragContents(listOf("application/pdf", "image/png")).belongsInLibrary())
        assertTrue(DragContents(listOf("text/uri-list")).belongsInLibrary())
        assertFalse(DragContents(listOf("text/plain", "text/html")).belongsInLibrary())
        assertFalse(DragContents(listOf("text/plain", "text/vnd.android.intent", "chrome/link")).belongsInLibrary())
        assertFalse(DragContents(listOf("image/jpeg"), isFromLogDate = true).belongsInLibrary())
    }
}
