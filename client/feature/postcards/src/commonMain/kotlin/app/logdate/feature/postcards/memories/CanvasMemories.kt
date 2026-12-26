package app.logdate.feature.postcards.memories

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.client.repository.transcription.TranscriptionRepository
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A photo that can go on a canvas. */
data class MemoryPhoto(
    val mediaUri: String,
    val momentRef: Uuid,
    val takenAt: Instant? = null,
    val caption: String = "",
    /** Width divided by height, or null until the picture has been read. */
    val aspectRatio: Float? = null,
    /** What it shows, for people who can't see it. */
    val altText: String = "",
)

/** Something someone wrote or said. */
data class MemoryWords(
    val id: Uuid,
    val text: String,
    val at: Instant,
    val isSpoken: Boolean,
)

/** Everything kept from one day that can go on a canvas. */
data class DayMaterial(
    val day: LocalDate,
    val photos: List<MemoryPhoto> = emptyList(),
    val words: List<MemoryWords> = emptyList(),
    val places: List<String> = emptyList(),
)

/** Finds photos, words and places to put on a canvas. */
interface CanvasMemories {
    fun observeDay(day: LocalDate): Flow<DayMaterial>

    /** Every photo LogDate knows, newest first. */
    fun observeAllPhotos(): Flow<List<MemoryPhoto>>

    /** The photos behind [mediaIds], in that order. Ids that no longer exist are skipped. */
    suspend fun photos(mediaIds: List<Uuid>): List<MemoryPhoto>

    /** One photo for each month of [year] that has any, in order, with the month's number. */
    suspend fun photoOfEachMonth(year: Int): List<Pair<Int, MemoryPhoto>>

    /** [photos] with their real shapes read. One that takes too long comes back without its shape, so nothing waits for it. */
    suspend fun withShapes(photos: List<MemoryPhoto>): List<MemoryPhoto>
}

/** Reads a picture's shape: width divided by height, or null when the picture can't be opened. */
fun interface PictureShapes {
    suspend fun aspectRatio(uri: String): Float?
}

class RepositoryCanvasMemories(
    private val notes: JournalNotesRepository,
    private val transcriptions: TranscriptionRepository,
    private val media: IndexedMediaRepository,
    private val shapes: PictureShapes,
    private val timeZone: () -> TimeZone = TimeZone.Companion::currentSystemDefault,
    /** Runs the reading of files, which can't be stopped once it has begun and so must not be waited for. */
    private val reading: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) : CanvasMemories {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeDay(day: LocalDate): Flow<DayMaterial> {
        val zone = timeZone()
        val indexed = media.getForPeriod(day.atStartOfDayIn(zone), day.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone))
        return combine(notes.observeNotesForDay(day), indexed, ::Pair).flatMapLatest { (dayNotes, dayMedia) ->
            val spoken = dayNotes.filterIsInstance<JournalNote.Audio>()
            val transcripts =
                if (spoken.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    transcriptions.observeTranscriptions(spoken.mapTo(mutableSetOf()) { it.uid }).map { all ->
                        all.associate { it.noteId to it.text.orEmpty() }
                    }
                }
            transcripts.map { textByNote ->
                DayMaterial(
                    day = day,
                    photos = photosOf(dayNotes, dayMedia),
                    words = wordsOf(dayNotes, textByNote),
                    places =
                        dayNotes
                            .sortedBy { it.creationTimestamp }
                            .mapNotNull {
                                it.location?.displayName?.takeIf(
                                    String::isNotBlank,
                                )
                            }.distinct(),
                )
            }
        }
    }

    override fun observeAllPhotos(): Flow<List<MemoryPhoto>> =
        media.observeAllMedia().map { all -> all.filterIsInstance<IndexedMedia.Image>().map(IndexedMedia.Image::toPhoto) }

    override suspend fun photos(mediaIds: List<Uuid>): List<MemoryPhoto> =
        mediaIds.mapNotNull { id ->
            (media.getByUid(id) as? IndexedMedia.Image)?.toPhoto() ?: (notes.getNoteById(id) as? JournalNote.Image)?.toPhoto()
        }

    override suspend fun photoOfEachMonth(year: Int): List<Pair<Int, MemoryPhoto>> {
        val zone = timeZone()
        val start = LocalDate(year, 1, 1).atStartOfDayIn(zone)
        val end = LocalDate(year + 1, 1, 1).atStartOfDayIn(zone)
        val yearNotes = notes.observeNotesInRange(start, end).first()
        val yearMedia = media.getForPeriod(start, end).first()

        val wordsByDay =
            yearNotes
                .filterIsInstance<JournalNote.Text>()
                .groupBy { it.creationTimestamp.toLocalDateTime(zone).date }
                .mapValues { (_, dayNotes) -> dayNotes.sumOf { it.content.length } }

        return photosOf(yearNotes, yearMedia)
            .mapNotNull { photo ->
                photo.takenAt
                    ?.toLocalDateTime(zone)
                    ?.date
                    ?.let { it to photo }
            }.filter { (day, _) -> day.year == year }
            .groupBy { (day, _) -> day.month.number }
            .toList()
            .sortedBy { (month, _) -> month }
            .map { (month, candidates) ->
                month to
                    candidates
                        .maxWith(
                            compareBy<Pair<LocalDate, MemoryPhoto>> { (_, photo) -> photo.caption.isNotBlank() }
                                .thenBy { (day, _) -> wordsByDay[day] ?: 0 },
                        ).second
            }
    }

    override suspend fun withShapes(photos: List<MemoryPhoto>): List<MemoryPhoto> {
        val found = photos.map { photo -> reading.async { photo.aspectRatio ?: shapeOf(photo.mediaUri) } }
        withTimeoutOrNull(LONGEST_WAIT) { found.joinAll() }
        return photos.zip(found) { photo, shape ->
            if (shape.isCompleted) photo.copy(aspectRatio = shape.await()) else photo
        }
    }

    private suspend fun shapeOf(uri: String): Float? =
        try {
            shapes.aspectRatio(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.w("Could not read a photo's shape", e)
            null
        }

    /** Photos added to entries and photos LogDate found on the device, oldest first, each once. */
    private fun photosOf(
        notes: List<JournalNote>,
        media: List<IndexedMedia>,
    ): List<MemoryPhoto> =
        (
            notes.filterIsInstance<JournalNote.Image>().map(JournalNote.Image::toPhoto) +
                media.filterIsInstance<IndexedMedia.Image>().map(IndexedMedia.Image::toPhoto)
        ).distinctBy { it.mediaUri }
            .sortedBy { it.takenAt }

    private fun wordsOf(
        notes: List<JournalNote>,
        transcripts: Map<Uuid, String>,
    ): List<MemoryWords> =
        notes
            .mapNotNull { note ->
                when (note) {
                    is JournalNote.Text -> MemoryWords(note.uid, note.content, note.creationTimestamp, isSpoken = false)
                    is JournalNote.Audio -> MemoryWords(note.uid, transcripts[note.uid].orEmpty(), note.creationTimestamp, isSpoken = true)
                    else -> null
                }
            }.filter { it.text.isNotBlank() }
            .sortedBy { it.at }
}

private fun IndexedMedia.Image.toPhoto(): MemoryPhoto {
    val width = widthPx ?: 0
    val height = heightPx ?: 0
    val aspectRatio = if (width > 0 && height > 0) width.toFloat() / height else null
    return MemoryPhoto(uri, uid, timestamp, caption.orEmpty(), aspectRatio)
}

private fun JournalNote.Image.toPhoto(): MemoryPhoto = MemoryPhoto(mediaRef, uid, creationTimestamp, caption, altText = altText)

/** How long a new canvas waits for the shapes of its photos. Nothing on it can be used before then. */
private val LONGEST_WAIT = 2.seconds
