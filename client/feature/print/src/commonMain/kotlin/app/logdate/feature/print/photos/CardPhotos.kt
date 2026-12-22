package app.logdate.feature.print.photos

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.media.IndexedMediaRepository
import kotlinx.coroutines.flow.first
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus

/**
 * A picture that can go on a card.
 *
 * @property altText What it shows, for people who can't see it.
 */
data class CardPhoto(
    val uri: String,
    val altText: String = "",
)

/** Finds other pictures someone might rather print. */
fun interface CardPhotos {
    /** The picture at [uri] first, then the others from [day]. Just the one when its day isn't known. */
    suspend fun near(
        uri: String,
        day: LocalDate?,
    ): List<CardPhoto>
}

class RepositoryCardPhotos(
    private val notes: JournalNotesRepository,
    private val media: IndexedMediaRepository,
    private val timeZone: () -> TimeZone = TimeZone::currentSystemDefault,
) : CardPhotos {
    override suspend fun near(
        uri: String,
        day: LocalDate?,
    ): List<CardPhoto> {
        val ofDay = if (day == null) emptyList() else photosOf(day)
        val chosen = ofDay.find { it.uri == uri } ?: CardPhoto(uri)
        return (listOf(chosen) + ofDay).distinctBy { it.uri }.take(MAX_PHOTOS)
    }

    private suspend fun photosOf(day: LocalDate): List<CardPhoto> {
        val zone = timeZone()
        val indexed = media.getForPeriod(day.atStartOfDayIn(zone), day.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)).first()
        val inEntries = notes.observeNotesForDay(day).first().filterIsInstance<JournalNote.Image>()
        return inEntries.map { CardPhoto(it.mediaRef, it.altText.ifBlank { it.caption }) } +
            indexed.filterIsInstance<IndexedMedia.Image>().map { CardPhoto(it.uri, it.caption.orEmpty()) }
    }

    private companion object {
        const val MAX_PHOTOS = 24
    }
}
