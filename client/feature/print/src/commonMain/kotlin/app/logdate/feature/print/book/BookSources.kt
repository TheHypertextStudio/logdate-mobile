package app.logdate.feature.print.book

import app.logdate.client.media.MediaSizeReader
import app.logdate.client.repository.journals.JournalContentRepository
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.JournalRepository
import app.logdate.shared.model.Journal
import app.logdate.shared.model.PhotoPresentation
import app.logdate.util.toReadableDateShort
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.uuid.Uuid

/** Something a book can be made from. */
sealed interface BookSource {
    val id: String
    val title: String
    val coverUri: String?

    data class Year(
        val year: Int,
        override val coverUri: String?,
    ) : BookSource {
        override val id: String get() = "year:$year"
        override val title: String get() = year.toString()
    }

    data class OfJournal(
        val journalId: Uuid,
        override val title: String,
        override val coverUri: String?,
        val entries: Int,
    ) : BookSource {
        override val id: String get() = journalSourceId(journalId)
    }
}

/** What [BookSource.id] is for the journal with [journalId]. */
fun journalSourceId(journalId: Uuid): String = "journal:$journalId"

/** Finds what books can be made from, and makes them. */
interface BookSources {
    /** Everything there is, with the latest years first and then the journals changed last. */
    suspend fun all(): List<BookSource>

    /** A book with the pictures and words of [source], ready to be changed. */
    suspend fun make(source: BookSource): BookDraft
}

class RepositoryBookSources(
    private val notes: JournalNotesRepository,
    private val journals: JournalRepository,
    private val contents: JournalContentRepository,
    private val sizes: MediaSizeReader,
    private val timeZone: () -> TimeZone = TimeZone::currentSystemDefault,
    private val nameDay: (LocalDate) -> String = { it.toReadableDateShort() },
) : BookSources {
    override suspend fun all(): List<BookSource> = years() + ofJournals()

    private suspend fun years(): List<BookSource> =
        notes.mediaNotesObserved
            .first()
            .filterIsInstance<JournalNote.Image>()
            .groupBy { it.day().year }
            .entries
            .sortedByDescending { it.key }
            .take(YEARS_SHOWN)
            .map { (year, photos) -> BookSource.Year(year, photos.maxBy { it.creationTimestamp }.mediaRef) }

    private suspend fun ofJournals(): List<BookSource> =
        journals.allJournalsObserved
            .first()
            .sortedByDescending { it.lastUpdated }
            .take(JOURNALS_SHOWN)
            .mapNotNull { ofJournal(it) }

    private suspend fun ofJournal(journal: Journal): BookSource? {
        val inside = contents.observeContentForJournal(journal.id).first()
        if (inside.none { it is JournalNote.Image || it is JournalNote.Text }) return null
        val photo = journal.coverImageUri ?: inside.filterIsInstance<JournalNote.Image>().maxByOrNull { it.creationTimestamp }?.mediaRef
        return BookSource.OfJournal(journal.id, journal.title, photo, inside.size)
    }

    override suspend fun make(source: BookSource): BookDraft {
        val all =
            when (source) {
                is BookSource.Year -> notes.allNotesObserved.first().filter { it.day().year == source.year }
                is BookSource.OfJournal -> contents.observeContentForJournal(source.journalId).first()
            }
        val entries = all.sortedBy { it.creationTimestamp }.mapNotNull { it.forBook() }
        val book = BookMaker(aspectRatio = ::aspectRatio).make(source.title, entries, isPicked = source is BookSource.Year)
        return book.copy(source = source.id, cover = BookCover(source.coverUri ?: book.pictures.firstOrNull()?.uri))
    }

    private suspend fun aspectRatio(uri: String): Float? = sizes.readSize(uri, isVideo = false)?.let { it.widthPx.toFloat() / it.heightPx }

    private fun JournalNote.forBook(): BookEntry? =
        when (this) {
            is JournalNote.Image -> {
                BookEntry.Picture(
                    day = day(),
                    uri = mediaRef,
                    caption = caption,
                    altText = altText,
                    isFramed = presentation == PhotoPresentation.Framed,
                )
            }

            is JournalNote.Text -> {
                BookEntry.Words(day(), nameDay(day()), content).takeIf { content.isNotBlank() }
            }

            else -> {
                null
            }
        }

    /** The day it belongs to where it was written, which may not be where the person is now. */
    private fun JournalNote.day(): LocalDate = creationTimestamp.toLocalDateTime(zone()).date

    private fun JournalNote.zone(): TimeZone =
        try {
            timeZoneId?.let(TimeZone::of) ?: timeZone()
        } catch (_: IllegalArgumentException) {
            // The zone is newer than this device's list of them.
            timeZone()
        }

    private companion object {
        const val YEARS_SHOWN = 3
        const val JOURNALS_SHOWN = 20
    }
}
