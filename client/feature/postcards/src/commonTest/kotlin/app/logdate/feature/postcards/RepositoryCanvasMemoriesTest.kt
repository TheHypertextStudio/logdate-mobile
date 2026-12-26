package app.logdate.feature.postcards

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.transcription.TranscriptionData
import app.logdate.client.repository.transcription.TranscriptionStatus
import app.logdate.feature.postcards.fakes.FakeIndexedMediaRepository
import app.logdate.feature.postcards.fakes.FakeJournalNotesRepository
import app.logdate.feature.postcards.fakes.FakeTranscriptionRepository
import app.logdate.feature.postcards.memories.RepositoryCanvasMemories
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class RepositoryCanvasMemoriesTest {
    private val day = LocalDate(2026, 6, 14)

    @Test
    fun `a day has each photo once with the oldest first`() =
        runTest {
            val memories =
                memories(
                    notes = listOf(image("2026-06-14T15:00:00Z", "file:///b.jpg"), image("2026-06-13T15:00:00Z", "file:///other-day.jpg")),
                    media =
                        listOf(
                            IndexedMedia.Image(Uuid.random(), "file:///b.jpg", at("2026-06-14T15:00:00Z")),
                            IndexedMedia.Image(Uuid.random(), "file:///a.jpg", at("2026-06-14T09:00:00Z")),
                        ),
                )

            assertEquals(
                listOf("file:///a.jpg", "file:///b.jpg"),
                memories
                    .observeDay(day)
                    .first()
                    .photos
                    .map { it.mediaUri },
            )
        }

    @Test
    fun `a day has written words and transcribed voice notes and named places`() =
        runTest {
            val lake = NoteLocation(place = NotePlace(Uuid.random(), "Mirror Lake"))
            val voice = audio("2026-06-14T16:00:00Z")
            val untranscribed = audio("2026-06-14T17:00:00Z")
            val memories =
                memories(
                    notes =
                        listOf(
                            voice,
                            untranscribed,
                            text("2026-06-14T15:00:00Z", "We swam", lake),
                            text("2026-06-14T18:00:00Z", "  ", lake),
                        ),
                    transcriptions = listOf(transcription(voice.uid, "Listen to the loons")),
                )

            val material = memories.observeDay(day).first()

            assertEquals(listOf("We swam" to false, "Listen to the loons" to true), material.words.map { it.text to it.isSpoken })
            assertEquals(listOf("Mirror Lake"), material.places)
        }

    @Test
    fun `picked photos come back in the order they were picked`() =
        runTest {
            val indexed = IndexedMedia.Image(Uuid.random(), "file:///indexed.jpg", at("2026-06-14T09:00:00Z"))
            val note = image("2026-06-14T15:00:00Z", "file:///note.jpg")
            val memories = memories(notes = listOf(note), media = listOf(indexed))

            val picked = memories.photos(listOf(note.uid, Uuid.random(), indexed.uid))

            assertEquals(listOf("file:///note.jpg", "file:///indexed.jpg"), picked.map { it.mediaUri })
        }

    @Test
    fun `each month gets one photo and prefers captioned ones and then days with the most words`() =
        runTest {
            val memories =
                memories(
                    notes =
                        listOf(
                            image("2026-01-05T12:00:00Z", "file:///jan-plain.jpg"),
                            image("2026-01-20T12:00:00Z", "file:///jan-captioned.jpg", caption = "First snow"),
                            image("2026-03-02T12:00:00Z", "file:///march-quiet.jpg"),
                            image("2026-03-09T12:00:00Z", "file:///march-written.jpg"),
                            text("2026-03-09T13:00:00Z", "The longest day of the whole month, and I want to keep it."),
                            image("2025-12-31T12:00:00Z", "file:///last-year.jpg"),
                        ),
                )

            val months = memories.photoOfEachMonth(2026).map { (month, photo) -> month to photo.mediaUri }

            assertEquals(listOf(1 to "file:///jan-captioned.jpg", 3 to "file:///march-written.jpg"), months)
        }

    @Test
    fun `shapes already known are not read again`() =
        runTest {
            val known = IndexedMedia.Image(Uuid.random(), "file:///known.jpg", at("2026-06-14T09:00:00Z"), widthPx = 400, heightPx = 200)
            val unknown = IndexedMedia.Image(Uuid.random(), "file:///unknown.jpg", at("2026-06-14T10:00:00Z"), widthPx = 0, heightPx = 0)
            val read = mutableListOf<String>()
            val memories =
                memories(media = listOf(known, unknown)) { uri ->
                    read += uri
                    0.75f
                }

            val shaped = memories.withShapes(memories.observeDay(day).first().photos)

            assertEquals(listOf<Float?>(2f, 0.75f), shaped.map { it.aspectRatio })
            assertEquals(listOf("file:///unknown.jpg"), read)
        }

    @Test
    fun `a photo whose file never answers does not hold up the others`() =
        runTest {
            val stuck = IndexedMedia.Image(Uuid.random(), "content://cloud/stuck", at("2026-06-14T09:00:00Z"))
            val broken = IndexedMedia.Image(Uuid.random(), "content://cloud/broken", at("2026-06-14T10:00:00Z"))
            val fine = IndexedMedia.Image(Uuid.random(), "file:///fine.jpg", at("2026-06-14T11:00:00Z"))
            val memories =
                memories(media = listOf(stuck, broken, fine)) { uri ->
                    when (uri) {
                        stuck.uri -> awaitCancellation()
                        broken.uri -> error("no such file")
                        else -> 0.75f
                    }
                }

            val shaped = memories.withShapes(memories.observeDay(day).first().photos)

            assertEquals(listOf(null, null, 0.75f), shaped.map { it.aspectRatio })
            assertTrue(currentTime <= 2_000, "The canvas opened after $currentTime ms")
        }

    private fun TestScope.memories(
        notes: List<JournalNote> = emptyList(),
        media: List<IndexedMedia> = emptyList(),
        transcriptions: List<TranscriptionData> = emptyList(),
        shape: suspend (String) -> Float? = { null },
    ) = RepositoryCanvasMemories(
        notes = FakeJournalNotesRepository(notes),
        transcriptions = FakeTranscriptionRepository(transcriptions),
        media = FakeIndexedMediaRepository(media),
        shapes = { shape(it) },
        timeZone = { TimeZone.UTC },
        reading = backgroundScope,
    )

    private fun at(time: String) = Instant.parse(time)

    private fun image(
        time: String,
        uri: String,
        caption: String = "",
    ) = JournalNote.Image(creationTimestamp = at(time), lastUpdated = at(time), mediaRef = uri, caption = caption)

    private fun text(
        time: String,
        content: String,
        location: NoteLocation? = null,
    ) = JournalNote.Text(creationTimestamp = at(time), lastUpdated = at(time), content = content, location = location)

    private fun audio(time: String) =
        JournalNote.Audio(creationTimestamp = at(time), lastUpdated = at(time), mediaRef = "file:///voice.m4a")

    private fun transcription(
        noteId: Uuid,
        text: String,
    ) = TranscriptionData(
        noteId = noteId,
        text = text,
        status = TranscriptionStatus.COMPLETED,
        created = at("2026-06-14T16:00:00Z"),
        lastUpdated = at("2026-06-14T16:00:00Z"),
        id = Uuid.random(),
    )
}
