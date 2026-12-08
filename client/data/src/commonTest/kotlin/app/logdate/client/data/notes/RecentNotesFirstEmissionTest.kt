package app.logdate.client.data.notes

import app.logdate.client.data.fakes.FakeAudioNoteDao
import app.logdate.client.data.fakes.FakeImageNoteDao
import app.logdate.client.data.fakes.FakeJournalContentDao
import app.logdate.client.data.fakes.FakeMediaCaptionDao
import app.logdate.client.data.fakes.FakeTextNoteDao
import app.logdate.client.data.fakes.FakeVideoNoteDao
import app.logdate.client.database.dao.MediaCaptionDao
import app.logdate.client.database.entities.AudioNoteEntity
import app.logdate.client.database.entities.ImageNoteEntity
import app.logdate.client.database.entities.MediaCaptionEntity
import app.logdate.client.database.entities.TextNoteEntity
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NotePlace
import app.logdate.client.repository.transcription.TranscriptDocument
import app.logdate.client.repository.transcription.TranscriptionData
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.client.repository.transcription.TranscriptionStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class RecentNotesFirstEmissionTest {
    @Test
    fun `recent local entries appear before place and caption indexes`() =
        runTest {
            val texts = FakeTextNoteDao()
            repeat(827) { index ->
                val created = Instant.fromEpochMilliseconds(index * 60_000L)
                texts.addNote(TextNoteEntity(content = "Saved entry $index", created = created, lastUpdated = created))
            }
            val captions =
                object : MediaCaptionDao by FakeMediaCaptionDao() {
                    override fun observeAll(): Flow<List<MediaCaptionEntity>> = flow { awaitCancellation() }
                }
            val places =
                object : NotePlaceResolver {
                    override suspend fun get(placeId: Uuid): NotePlace? = null

                    override fun observeAll(): Flow<Map<Uuid, NotePlace>> = flow { awaitCancellation() }
                }
            val queries =
                JournalNoteQueries(
                    texts,
                    FakeImageNoteDao(),
                    FakeAudioNoteDao(),
                    FakeVideoNoteDao(),
                    FakeJournalContentDao(),
                    captions,
                    places,
                    null,
                )
            val observed = mutableListOf<List<JournalNote>>()
            backgroundScope.launch { queries.observeRecentNotes(50).collect { observed += it } }

            runCurrent()

            assertEquals(50, observed.lastOrNull()?.size)
            assertEquals("Saved entry 826", (observed.lastOrNull()?.first() as? JournalNote.Text)?.content)
        }

    @Test
    fun `recent entries query only scoped ids and never observe entire secondary tables`() =
        runTest {
            val place = NotePlace(id = Uuid.random(), name = "Coffee Shop", latitude = 37.7749, longitude = -122.4194)
            val olderExcludedPlaceId = Uuid.random()
            val texts = FakeTextNoteDao()
            repeat(48) { index ->
                val created = Instant.fromEpochMilliseconds((index + 1) * 60_000L)
                texts.addNote(TextNoteEntity(content = "Entry $index", created = created, lastUpdated = created))
            }
            val olderAudio =
                AudioNoteEntity(
                    contentUri = "file:///older.m4a",
                    durationMs = 5_000,
                    created = Instant.fromEpochMilliseconds(0L),
                    lastUpdated = Instant.fromEpochMilliseconds(0L),
                    placeId = olderExcludedPlaceId,
                )
            val recentText =
                TextNoteEntity(
                    content = "Latest thought",
                    created = Instant.fromEpochMilliseconds(100 * 60_000L),
                    lastUpdated = Instant.fromEpochMilliseconds(100 * 60_000L),
                    placeId = place.id,
                )
            val recentImage =
                ImageNoteEntity(
                    contentUri = "file:///recent.jpg",
                    created = Instant.fromEpochMilliseconds(99 * 60_000L),
                    lastUpdated = Instant.fromEpochMilliseconds(99 * 60_000L),
                    placeId = place.id,
                )
            val recentAudio =
                AudioNoteEntity(
                    contentUri = "file:///recent.m4a",
                    durationMs = 12_000,
                    created = Instant.fromEpochMilliseconds(98 * 60_000L),
                    lastUpdated = Instant.fromEpochMilliseconds(98 * 60_000L),
                )
            texts.addNote(recentText)
            val images = FakeImageNoteDao().apply { addNote(recentImage) }
            val audio =
                FakeAudioNoteDao().apply {
                    addNote(olderAudio)
                    addNote(recentAudio)
                }

            val captionDelegate =
                FakeMediaCaptionDao().apply {
                    upsertCaption(MediaCaptionEntity(recentImage.uid, "Morning espresso"))
                    upsertCaption(MediaCaptionEntity(olderAudio.uid, "Ignored old caption"))
                }
            var captionObserveAllCalls = 0
            val captionBatches = mutableListOf<Set<Uuid>>()
            val captions =
                object : MediaCaptionDao by captionDelegate {
                    override fun observeAll(): Flow<List<MediaCaptionEntity>> {
                        captionObserveAllCalls += 1
                        error("observeAll must not be called")
                    }

                    override fun observeCaptions(noteIds: List<Uuid>): Flow<List<MediaCaptionEntity>> {
                        captionBatches += noteIds.toSet()
                        return captionDelegate.observeCaptions(noteIds)
                    }
                }

            var placeObserveAllCalls = 0
            val placeBatches = mutableListOf<Set<Uuid>>()
            val places =
                object : NotePlaceResolver {
                    override suspend fun get(placeId: Uuid): NotePlace? = null

                    override fun observeAll(): Flow<Map<Uuid, NotePlace>> {
                        placeObserveAllCalls += 1
                        error("observeAll must not be called")
                    }

                    override fun observeByIds(placeIds: Set<Uuid>): Flow<Map<Uuid, NotePlace>> {
                        placeBatches += placeIds
                        return flowOf(mapOf(place.id to place).filterKeys { it in placeIds })
                    }
                }

            val transcript =
                TranscriptionData(
                    noteId = recentAudio.uid,
                    text = "Scoped transcript",
                    transcriptDocument = TranscriptDocument.fromPlainText("Scoped transcript"),
                    status = TranscriptionStatus.COMPLETED,
                    created = recentAudio.created,
                    lastUpdated = recentAudio.lastUpdated,
                    id = Uuid.random(),
                )
            var transcriptObserveAllCalls = 0
            val transcriptBatches = mutableListOf<Set<Uuid>>()
            val transcriptions =
                RecordingTranscriptionRepository(
                    onObserveAll = {
                        transcriptObserveAllCalls += 1
                        error("observeAllTranscriptions must not be called")
                    },
                    onObserveByIds = { noteIds ->
                        transcriptBatches += noteIds
                        flowOf(listOf(transcript).filter { it.noteId in noteIds })
                    },
                )

            val queries =
                JournalNoteQueries(
                    texts,
                    images,
                    audio,
                    FakeVideoNoteDao(),
                    FakeJournalContentDao(),
                    captions,
                    places,
                    transcriptions,
                )
            val observed = mutableListOf<List<JournalNote>>()
            backgroundScope.launch { queries.observeRecentNotes(50).collect { observed += it } }

            runCurrent()

            val latest = observed.last()
            assertEquals(50, latest.size)
            assertEquals(place, latest[0].location?.place)
            assertEquals("Morning espresso", (latest[1] as JournalNote.Image).caption)
            assertEquals("Scoped transcript", (latest[2] as JournalNote.Audio).transcript?.plainText)
            assertEquals(0, captionObserveAllCalls)
            assertEquals(0, placeObserveAllCalls)
            assertEquals(0, transcriptObserveAllCalls)
            assertEquals(listOf(setOf(recentImage.uid, recentAudio.uid)), captionBatches)
            assertEquals(listOf(setOf(place.id)), placeBatches)
            assertEquals(listOf(setOf(recentAudio.uid)), transcriptBatches)
        }

    @Test
    fun `recent entries emit a single snapshot when secondary tables resolve empty`() =
        runTest {
            val placeId = Uuid.random()
            val textNote =
                TextNoteEntity(
                    content = "Quiet day",
                    created = Instant.fromEpochMilliseconds(30_000L),
                    lastUpdated = Instant.fromEpochMilliseconds(30_000L),
                    placeId = placeId,
                )
            val imageNote =
                ImageNoteEntity(
                    contentUri = "file:///quiet.jpg",
                    created = Instant.fromEpochMilliseconds(20_000L),
                    lastUpdated = Instant.fromEpochMilliseconds(20_000L),
                )
            val audioNote =
                AudioNoteEntity(
                    contentUri = "file:///quiet.m4a",
                    durationMs = 4_000,
                    created = Instant.fromEpochMilliseconds(10_000L),
                    lastUpdated = Instant.fromEpochMilliseconds(10_000L),
                )
            val texts = FakeTextNoteDao().apply { addNote(textNote) }
            val images = FakeImageNoteDao().apply { addNote(imageNote) }
            val audio = FakeAudioNoteDao().apply { addNote(audioNote) }
            val captions = FakeMediaCaptionDao()
            val placeBatches = mutableListOf<Set<Uuid>>()
            val places =
                object : NotePlaceResolver {
                    override suspend fun get(placeId: Uuid): NotePlace? = null

                    override fun observeAll(): Flow<Map<Uuid, NotePlace>> = flowOf(emptyMap())

                    override fun observeByIds(placeIds: Set<Uuid>): Flow<Map<Uuid, NotePlace>> {
                        placeBatches += placeIds
                        return flowOf(emptyMap())
                    }
                }
            val transcriptBatches = mutableListOf<Set<Uuid>>()
            val transcriptions =
                RecordingTranscriptionRepository(
                    onObserveAll = { flowOf(emptyList()) },
                    onObserveByIds = { noteIds ->
                        transcriptBatches += noteIds
                        flowOf(emptyList())
                    },
                )
            val queries =
                JournalNoteQueries(
                    texts,
                    images,
                    audio,
                    FakeVideoNoteDao(),
                    FakeJournalContentDao(),
                    captions,
                    places,
                    transcriptions,
                )
            val observed = mutableListOf<List<JournalNote>>()
            backgroundScope.launch { queries.observeRecentNotes(50).collect { observed += it } }

            runCurrent()

            assertEquals(1, observed.size)
            assertEquals(listOf(textNote.uid, imageNote.uid, audioNote.uid), observed.single().map(JournalNote::uid))
            assertEquals(listOf(setOf(placeId)), placeBatches)
            assertEquals(listOf(setOf(audioNote.uid)), transcriptBatches)
        }

    private class RecordingTranscriptionRepository(
        private val onObserveAll: () -> Flow<List<TranscriptionData>>,
        private val onObserveByIds: (Set<Uuid>) -> Flow<List<TranscriptionData>>,
    ) : TranscriptionRepository {
        override fun observeAllTranscriptions(): Flow<List<TranscriptionData>> = onObserveAll()

        override fun observeTranscriptions(noteIds: Set<Uuid>): Flow<List<TranscriptionData>> = onObserveByIds(noteIds)

        override suspend fun requestTranscription(noteId: Uuid): Boolean = false

        override suspend fun getTranscription(noteId: Uuid): TranscriptionData? = null

        override fun observeTranscription(noteId: Uuid): Flow<TranscriptionData?> = flowOf(null)

        override suspend fun getPendingTranscriptions(): List<TranscriptionData> = emptyList()

        override suspend fun updateTranscription(
            noteId: Uuid,
            text: String?,
            status: TranscriptionStatus,
            errorMessage: String?,
        ): Boolean = false

        override suspend fun deleteTranscription(noteId: Uuid): Boolean = false
    }
}
