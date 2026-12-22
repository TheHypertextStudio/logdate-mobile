package app.logdate.feature.print.book

import app.logdate.client.media.MediaSizeReader
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.media.MediaPixelSize
import app.logdate.shared.model.Journal
import app.logdate.shared.model.PhotoPresentation
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class RepositoryBookSourcesTest {
    private val lake = Journal(title = "Lake house", lastUpdated = Instant.parse("2026-08-01T00:00:00Z"))
    private val theo = Journal(title = "Theo", lastUpdated = Instant.parse("2026-09-01T00:00:00Z"), coverImageUri = "cover")
    private val empty = Journal(title = "Ideas", lastUpdated = Instant.parse("2026-10-01T00:00:00Z"))
    private val dock = photo("2026-07-14T10:00:00Z", "dock")
    private val snow = photo("2025-02-01T10:00:00Z", "snow")
    private val words = text("2026-07-14T09:00:00Z", "We rowed out before breakfast.")
    private val journals = FakeJournals(mapOf(lake to listOf(dock, words), theo to listOf(words), empty to emptyList()))

    @Test
    fun yearsComeFirstAndThenJournalsWithSomethingInThem() =
        runTest {
            val all = sources(snow, dock, words).all()

            assertEquals(listOf("2026", "2025", "Theo", "Lake house"), all.map { it.title })
            assertEquals(listOf("dock", "snow", "cover", "dock"), all.map { it.coverUri })
        }

    @Test
    fun aJournalIsReadFromItsFirstEntryToItsLast() =
        runTest {
            val library = sources()
            val book = library.make(library.all().single { it.id == journalSourceId(lake.id) })

            assertEquals(journalSourceId(lake.id), book.source)
            assertEquals("dock", book.cover.uri)
            assertEquals(
                listOf(
                    BookItem.Words(0, "Lake house"),
                    BookItem.Words(1, "2026-07-14", "We rowed out before breakfast."),
                    BookItem.Picture(2, "dock", style = PageStyle.TwoPages),
                ),
                book.items,
            )
        }

    @Test
    fun aYearHasNothingFromTheYearsAround() =
        runTest {
            // It was still 2025 where this was taken.
            val newYear = photo("2026-01-01T03:00:00Z", "fireworks", zone = "America/New_York")
            val library = sources(snow, newYear, dock)
            val years = library.all().filterIsInstance<BookSource.Year>()

            assertEquals(listOf("dock"), library.make(years[0]).pictures.map { it.uri })
            assertEquals(listOf("snow", "fireworks"), library.make(years[1]).pictures.map { it.uri })
        }

    @Test
    fun picturesKeepTheirWordsAndPaper() =
        runTest {
            val print = dock.copy(caption = " The dock ", altText = "A wooden dock", presentation = PhotoPresentation.Framed)
            val library = sources(print)

            assertEquals(
                BookItem.Picture(1, "dock", "The dock", "A wooden dock", PageStyle.Framed),
                library
                    .make(library.all().first())
                    .pictures
                    .single(),
            )
        }

    private fun sources(vararg notes: JournalNote) =
        RepositoryBookSources(
            notes = FakeNotes(notes.toList()),
            journals = journals,
            contents = journals.contents,
            sizes =
                object : MediaSizeReader {
                    override suspend fun readSize(
                        reference: String,
                        isVideo: Boolean,
                    ) = MediaPixelSize(4000, 3000)
                },
            timeZone = { TimeZone.UTC },
            nameDay = { it.toString() },
        )

    private fun photo(
        at: String,
        uri: String,
        zone: String? = null,
    ) = JournalNote.Image(creationTimestamp = Instant.parse(at), lastUpdated = Instant.parse(at), mediaRef = uri, timeZoneId = zone)

    private fun text(
        at: String,
        content: String,
    ) = JournalNote.Text(creationTimestamp = Instant.parse(at), lastUpdated = Instant.parse(at), content = content)
}
