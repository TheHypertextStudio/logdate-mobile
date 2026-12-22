package app.logdate.client.domain.media

import app.logdate.client.domain.di.InMemoryIndexedMediaRepository
import app.logdate.client.domain.streak.FakeNotesRepository
import app.logdate.client.media.MediaDetails
import app.logdate.client.media.MediaDetailsReader
import app.logdate.client.media.MediaKind
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.mediaRefOrNull
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.media.IndexedMediaRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

class AddMediaUseCaseTest {
    private val july = Instant.parse("2026-07-04T18:30:00Z")
    private val today = Instant.parse("2026-12-22T20:00:00Z")
    private val notes = Notes()
    private val index = Index()
    private val files =
        mutableMapOf<String, MediaDetails?>(
            "content://chat/beach" to MediaDetails(MediaKind.Photo, july),
            "content://chat/boat" to MediaDetails(MediaKind.Video, july),
            "content://chat/tickets.pdf" to null,
        )
    private val discarded = mutableListOf<String>()

    private val add =
        AddMediaUseCase(
            notesRepository = notes,
            indexedMediaRepository = index,
            detailsReader =
                object : MediaDetailsReader {
                    override suspend fun read(uri: String): MediaDetails? = files.getValue(uri)
                },
            copyIntoLogDate = { uri ->
                check("gone" !in uri) { "The other app closed" }
                "logdate-media:${uri.substringAfterLast('/')}"
            },
            discardCopy = { discarded += it },
            now = { today },
        )

    @Test
    fun `photos and videos are added on the day they were taken`() =
        runTest {
            val result = add(listOf("content://chat/beach", "content://chat/boat"))

            assertIs<JournalNote.Image>(notes.saved[0])
            assertIs<JournalNote.Video>(notes.saved[1])
            assertEquals(listOf(july, july), notes.saved.map { it.creationTimestamp })
            assertEquals(notes.saved.map { it.uid }, result.added.map { it.noteId })
        }

    @Test
    fun `a file that does not say when it was taken is added to today`() =
        runTest {
            files["content://chat/screenshot"] = MediaDetails(MediaKind.Photo, takenAt = null)
            add(listOf("content://chat/screenshot"))
            assertEquals(today, notes.saved.single().creationTimestamp)
        }

    @Test
    fun `a recording keeps its length`() =
        runTest {
            files["content://chat/song"] = MediaDetails(MediaKind.Recording, july, 42.seconds)
            add(listOf("content://chat/song"))
            assertEquals(42_000, assertIs<JournalNote.Audio>(notes.saved.single()).durationMs)
        }

    @Test
    fun `a file that can't be kept does not stop the rest`() =
        runTest {
            files["content://chat/gone"] = MediaDetails(MediaKind.Photo, july)
            var finished = 0
            val result = add(listOf("content://chat/tickets.pdf", "content://chat/gone", "content://chat/beach")) { finished = it }

            assertEquals(1, result.unsupported)
            assertEquals(1, result.unreadable)
            assertEquals(listOf("logdate-media:beach"), result.added.map { it.uri })
            assertEquals(3, finished)
        }

    @Test
    fun `a photo that is already in LogDate is not added again`() =
        runTest {
            val existing = JournalNote.Image(creationTimestamp = july, lastUpdated = july, mediaRef = "logdate-media:beach")
            notes.create(existing)
            val result = add(listOf("content://chat/beach"))

            assertEquals(listOf(existing.uid), result.existing)
            assertEquals(emptyList(), result.added)
            assertEquals(1, notes.saved.size)
        }

    @Test
    fun `the same photo twice in one go is added once`() =
        runTest {
            val result = add(listOf("content://chat/beach", "content://chat/beach"))
            assertEquals(1, notes.saved.size)
            assertEquals(1, result.added.size)
            assertEquals(emptyList(), result.existing)
        }

    @Test
    fun `an added phone photo takes the place of the link to it and keeps its words`() =
        runTest {
            val link = phonePhoto(number = 7)
            index.all.value = listOf(link, phonePhoto(number = 8))
            val picked = "content://media/picker/0/com.android.providers.media.photopicker/media/7"
            files[picked] = MediaDetails(MediaKind.Photo, july)
            val result = add(listOf(picked))

            assertEquals(listOf("content://media/external/images/media/8"), index.all.value.map { it.uri })
            assertEquals("Low tide", assertIs<JournalNote.Image>(notes.saved.single()).caption)

            add.undo(result.added)
            assertEquals(emptyList(), notes.saved)
            assertEquals(setOf(link.uri, "content://media/external/images/media/8"), index.all.value.mapTo(mutableSetOf()) { it.uri })
            assertEquals(
                "Low tide",
                index.all.value
                    .first { it.uri == link.uri }
                    .caption,
            )
        }

    @Test
    fun `undo takes out only what was just added`() =
        runTest {
            val existing = JournalNote.Image(creationTimestamp = july, lastUpdated = july, mediaRef = "logdate-media:beach")
            notes.create(existing)
            val result = add(listOf("content://chat/beach", "content://chat/boat"))
            add.undo(result.added)

            assertEquals(listOf(existing.uid), notes.saved.map { it.uid })
            assertEquals(listOf("logdate-media:boat"), discarded)
        }

    private fun phonePhoto(number: Int) =
        IndexedMedia.Image(Uuid.random(), "content://media/external/images/media/$number", july, caption = "Low tide")

    private class Notes(
        private val base: JournalNotesRepository = FakeNotesRepository(),
    ) : JournalNotesRepository by base {
        private val all = MutableStateFlow(emptyList<JournalNote>())
        val saved: List<JournalNote> get() = all.value

        override val allNotesObserved = all
        override val mediaNotesObserved = all

        override suspend fun create(note: JournalNote): Uuid {
            all.value += note
            return note.uid
        }

        override suspend fun removeById(noteId: Uuid) {
            all.value = all.value.filterNot { it.uid == noteId }
        }

        override suspend fun notesReferencingMediaPaths(paths: Set<String>): Set<String> =
            saved.mapNotNull { it.mediaRefOrNull() }.filterTo(mutableSetOf()) { it in paths }
    }

    private class Index(
        base: IndexedMediaRepository = InMemoryIndexedMediaRepository(),
    ) : IndexedMediaRepository by base {
        val all = MutableStateFlow(emptyList<IndexedMedia>())

        override fun observeAllMedia(): Flow<List<IndexedMedia>> = all

        override suspend fun remove(uid: Uuid): Boolean {
            all.value = all.value.filterNot { it.uid == uid }
            return true
        }

        override suspend fun indexImage(
            uri: String,
            timestamp: Instant,
        ): IndexedMedia.Image = IndexedMedia.Image(Uuid.random(), uri, timestamp).also { all.value += it }

        override suspend fun updateCaption(
            uid: Uuid,
            caption: String?,
        ): IndexedMedia? {
            all.value = all.value.map { if (it.uid == uid) (it as IndexedMedia.Image).copy(caption = caption) else it }
            return all.value.firstOrNull { it.uid == uid }
        }
    }
}
