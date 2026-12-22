package app.logdate.client.domain.media

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.mediaRefOrNull
import app.logdate.client.repository.media.IndexedMediaRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.time.Instant
import kotlin.uuid.Uuid

class SaveDeviceMediaUseCaseTest {
    private val takenAt = Instant.parse("2026-07-04T18:30:00Z")
    private val notes = Notes()
    private val index = Index()
    private val copied = mutableListOf<String>()
    private val discarded = mutableListOf<String>()
    private var unreadable: String? = null

    private val save =
        SaveDeviceMediaUseCase(
            notesRepository = notes,
            indexedMediaRepository = index,
            copyIntoLogDate = { uri ->
                if (uri == unreadable) error("The photo was deleted")
                copied += uri
                uri.replace("content://", "logdate-media://")
            },
            discardCopy = { discarded += it },
            isLogDateFile = { it.startsWith("logdate-media://") },
        )

    @Test
    fun `a phone photo becomes an entry on the day it was taken`() =
        runTest {
            val photo = photo("beach")
            val saved = save(listOf(photo))

            val note = assertIs<JournalNote.Image>(notes.saved.single())
            assertEquals(takenAt, note.creationTimestamp)
            assertEquals("logdate-media://beach", note.mediaRef)
            assertEquals(listOf(SavedMedia(note.uid, note.mediaRef)), saved)
        }

    @Test
    fun `the phone link goes away once LogDate has its own copy`() =
        runTest {
            val photo = photo("beach")
            save(listOf(photo))
            assertEquals(listOf(photo.indexId), index.removed)
        }

    @Test
    fun `several items come back in the order they were given`() =
        runTest {
            val saved = save(listOf(photo("c"), photo("a").copy(isVideo = true), photo("b")))
            assertEquals(listOf("logdate-media://c", "logdate-media://a", "logdate-media://b"), saved.map { it.uri })
            assertIs<JournalNote.Video>(notes.saved[1])
        }

    @Test
    fun `one unreadable photo leaves nothing behind`() =
        runTest {
            unreadable = "content://gone"
            assertFailsWith<IllegalStateException> { save(listOf(photo("beach"), photo("gone"))) }

            assertEquals(emptyList(), notes.saved)
            assertEquals(emptyList(), index.removed)
            assertEquals(listOf("logdate-media://beach"), discarded)
        }

    @Test
    fun `a failed save keeps a copy that another entry already uses`() =
        runTest {
            notes.create(JournalNote.Image(creationTimestamp = takenAt, lastUpdated = takenAt, mediaRef = "logdate-media://beach"))
            unreadable = "content://gone"
            assertFailsWith<IllegalStateException> { save(listOf(photo("beach"), photo("gone"))) }
            assertEquals(emptyList(), discarded)
        }

    @Test
    fun `a photo that is already in an entry is not saved twice`() =
        runTest {
            val existing = JournalNote.Image(creationTimestamp = takenAt, lastUpdated = takenAt, mediaRef = "logdate-media://beach")
            notes.create(existing)
            val saved = save(listOf(photo("beach")))
            assertEquals(existing.uid, saved.single().noteId)
            assertEquals(1, notes.saved.size)
        }

    @Test
    fun `a LogDate file without an entry gets one and stays in the Library`() =
        runTest {
            val saved = save(listOf(DeviceMedia(Uuid.random(), "logdate-media://kept", takenAt, isVideo = false)))
            assertEquals("logdate-media://kept", saved.single().uri)
            assertEquals(emptyList(), copied)
            assertEquals(emptyList(), index.removed)
        }

    private fun photo(name: String) = DeviceMedia(Uuid.random(), "content://$name", takenAt, isVideo = false)

    private class Notes(
        private val base: JournalNotesRepository =
            app.logdate.client.domain.streak
                .FakeNotesRepository(),
    ) : JournalNotesRepository by base {
        private val all = MutableStateFlow(emptyList<JournalNote>())
        val saved: List<JournalNote> get() = all.value

        override val allNotesObserved = all

        override suspend fun create(note: JournalNote): Uuid {
            all.value += note
            return note.uid
        }

        override suspend fun notesReferencingMediaPaths(paths: Set<String>): Set<String> =
            saved.mapNotNull { it.mediaRefOrNull() }.filterTo(mutableSetOf()) { it in paths }
    }

    private class Index(
        base: IndexedMediaRepository =
            app.logdate.client.domain.di
                .InMemoryIndexedMediaRepository(),
    ) : IndexedMediaRepository by base {
        val removed = mutableListOf<Uuid>()

        override suspend fun remove(uid: Uuid): Boolean {
            removed += uid
            return true
        }
    }
}
