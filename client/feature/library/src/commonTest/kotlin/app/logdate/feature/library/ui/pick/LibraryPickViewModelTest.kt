package app.logdate.feature.library.ui.pick

import app.logdate.client.domain.media.SaveDeviceMediaUseCase
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.sharing.NoOpSharingLauncher
import app.logdate.client.sharing.SharingLauncher
import app.logdate.feature.library.fakes.FakeIndexedMediaRepository
import app.logdate.feature.library.fakes.FakeJournalContentRepository
import app.logdate.feature.library.fakes.FakeJournalNotesRepository
import app.logdate.feature.library.fakes.FakeJournalRepository
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.shared.model.Journal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryPickViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val takenAt = Instant.parse("2026-07-04T18:30:00Z")
    private val trip = Journal(title = "Trip")
    private val family = Journal(title = "Family")

    private val notes = FakeJournalNotesRepository()
    private val index = FakeIndexedMediaRepository()
    private val content = FakeJournalContentRepository()
    private val sharing = RecordingSharing()
    private var copy: suspend (String) -> String = { it.replace("content://", "logdate-media://") }

    private val viewModel by lazy {
        LibraryPickViewModel(
            saveDeviceMedia = SaveDeviceMediaUseCase(notes, index, { copy(it) }, {}, { it.startsWith("logdate-media://") }),
            journalContentRepository = content,
            journalRepository = FakeJournalRepository(listOf(trip, family)),
            sharingLauncher = sharing,
        )
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `sharing sends every file in the order it was picked`() =
        watching {
            viewModel.share(listOf(saved("b"), saved("a"), onPhone("c")))
            assertEquals(listOf(listOf("logdate-media://b", "logdate-media://a", "content://c")), sharing.shared)
        }

    @Test
    fun `a share that fails says so and the next one clears it`() =
        watching {
            sharing.failure = IllegalStateException("missing file")
            viewModel.share(listOf(saved("a")))
            assertEquals(LibraryPickProblem.Share, viewModel.uiState.value.problem)

            sharing.failure = null
            viewModel.share(listOf(saved("a")))
            assertNull(viewModel.uiState.value.problem)
        }

    @Test
    fun `writing about saved items opens the entry with them and saves nothing new`() =
        watching {
            viewModel.writeAbout(listOf(saved("b"), saved("a")))
            assertEquals(listOf("logdate-media://b", "logdate-media://a"), viewModel.uiState.value.readyToWrite)
            assertEquals(emptyList(), notes.allNotesObserved.first())
        }

    @Test
    fun `writing about a phone photo saves it to LogDate first`() =
        watching {
            val copying = CompletableDeferred<String>()
            copy = { copying.await() }
            viewModel.writeAbout(listOf(saved("a"), onPhone("b")))
            assertEquals(1, viewModel.uiState.value.savingCount)
            assertNull(viewModel.uiState.value.readyToWrite)

            copying.complete("logdate-media://b")
            assertNull(viewModel.uiState.value.savingCount)
            assertEquals(listOf("logdate-media://a", "logdate-media://b"), viewModel.uiState.value.readyToWrite)
            assertEquals(
                takenAt,
                notes.allNotesObserved
                    .first()
                    .single()
                    .creationTimestamp,
            )
        }

    @Test
    fun `an unreadable phone photo opens no entry and says why`() =
        watching {
            copy = { error("deleted") }
            viewModel.writeAbout(listOf(onPhone("b")))
            assertEquals(LibraryPickUiState(problem = LibraryPickProblem.Write), viewModel.uiState.value)
        }

    @Test
    fun `a journal is checked only when it holds every picked item`() =
        watching {
            val first = saved("a")
            val second = saved("b")
            content.setJournalsForContent(first.noteIds.single(), listOf(trip, family))
            content.setJournalsForContent(second.noteIds.single(), listOf(trip))
            viewModel.openJournals(listOf(first, second))
            assertEquals(LibraryPickJournals(listOf(trip, family), setOf(trip.id)), viewModel.uiState.value.journals)
        }

    @Test
    fun `unchecking a journal just checked leaves what was already in it`() =
        watching {
            val before = saved("a")
            val added = saved("b")
            content.setJournalsForContent(before.noteIds.single(), listOf(trip))
            viewModel.openJournals(listOf(before, added))

            viewModel.setInJournal(trip.id, add = true)
            assertEquals(setOf(before.noteIds.single(), added.noteIds.single()), content.contentIn(trip.id))
            viewModel.setInJournal(trip.id, add = false)
            assertEquals(setOf(before.noteIds.single()), content.contentIn(trip.id))
            assertFalse(viewModel.closeJournals())
        }

    @Test
    fun `unchecking a journal that already held everything takes it all out`() =
        watching {
            val item = saved("a")
            content.setJournalsForContent(item.noteIds.single(), listOf(trip))
            viewModel.openJournals(listOf(item))
            viewModel.setInJournal(trip.id, add = false)
            assertEquals(emptySet(), content.contentIn(trip.id))
        }

    @Test
    fun `a phone photo is saved once however many journals it goes in`() =
        watching {
            viewModel.openJournals(listOf(onPhone("b")))
            viewModel.setInJournal(trip.id, add = true)
            viewModel.setInJournal(family.id, add = true)

            val note = notes.allNotesObserved.first().single()
            assertEquals(setOf(note.uid), content.contentIn(trip.id))
            assertEquals(setOf(note.uid), content.contentIn(family.id))
            assertEquals(
                setOf(trip.id, family.id),
                viewModel.uiState.value.journals
                    ?.containing,
            )
            assertTrue(viewModel.closeJournals())
        }

    @Test
    fun `a journal shows as checked while the phone photo is still copying`() =
        watching {
            val copying = CompletableDeferred<String>()
            copy = { copying.await() }
            viewModel.openJournals(listOf(onPhone("b")))
            viewModel.setInJournal(trip.id, add = true)
            assertEquals(
                setOf(trip.id),
                viewModel.uiState.value.journals
                    ?.containing,
            )

            assertTrue(viewModel.closeJournals())
            copying.complete("logdate-media://b")
            assertEquals(1, content.contentIn(trip.id).size)
        }

    @Test
    fun `an unreadable phone photo closes the picker and says why`() =
        watching {
            copy = { error("deleted") }
            viewModel.openJournals(listOf(onPhone("b")))
            viewModel.setInJournal(trip.id, add = true)
            assertEquals(LibraryPickUiState(problem = LibraryPickProblem.AddToJournal), viewModel.uiState.value)
            assertEquals(emptySet(), content.contentIn(trip.id))
        }

    private fun watching(test: suspend TestScope.() -> Unit) =
        runTest(dispatcher) {
            backgroundScope.launch { viewModel.uiState.collect {} }
            test()
        }

    private fun saved(name: String) = item("logdate-media://$name", noteIds = listOf(Uuid.random()))

    private suspend fun onPhone(name: String): LibraryMediaItem {
        val link: IndexedMedia = index.indexImage("content://$name", takenAt)
        return item(link.uri, noteIds = emptyList()).copy(uid = link.uid)
    }

    private fun item(
        uri: String,
        noteIds: List<Uuid>,
    ) = LibraryMediaItem(
        uid = Uuid.random(),
        uri = uri,
        isVideo = false,
        timestamp = takenAt,
        noteIds = noteIds,
    )

    private class RecordingSharing : SharingLauncher by NoOpSharingLauncher {
        val shared = mutableListOf<List<String>>()
        var failure: Exception? = null

        override fun shareContent(
            text: String?,
            mediaUris: List<String>,
            title: String?,
            chooserTitle: String?,
            actions: List<app.logdate.client.sharing.ShareAction>,
        ) {
            failure?.let { throw it }
            shared += mediaUris
        }
    }
}
