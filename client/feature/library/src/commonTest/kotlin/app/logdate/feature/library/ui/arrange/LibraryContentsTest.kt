package app.logdate.feature.library.ui.arrange

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.feature.library.fakes.FakeJournalNotesRepository
import app.logdate.feature.library.fakes.fakeCanvas
import app.logdate.feature.library.fakes.fakeLibraryContents
import app.logdate.feature.library.fakes.fakeSticker
import app.logdate.feature.library.ui.LibraryGroupTitle
import app.logdate.feature.postcards.memories.CanvasCover
import app.logdate.shared.model.HandwritingDocument
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerPlace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid

class LibraryContentsTest {
    private val beach = NoteLocation(place = NotePlace(Uuid.random(), "Ocean Beach"))
    private val home = NoteLocation(place = NotePlace(Uuid.random(), "Home"))

    @Test
    fun `everything is shown by month with handwriting among the photos`() =
        runTest {
            val notes = listOf(photo(day = 0), handwriting(day = 1), video(day = 2), photo(day = 40))
            val library = library(notes)

            assertEquals(listOf(3, 1), library.groups.map { it.sources.size }.reversed())
            assertEquals(notes.map { it.uid }.reversed(), library.sources.map { it.id })
            assertEquals(listOf(LibraryKind.Photo, LibraryKind.Video, LibraryKind.Handwriting), library.kinds)
        }

    @Test
    fun `a chosen kind is all that is shown`() =
        runTest {
            val page = handwriting(day = 1)
            val library = library(listOf(photo(day = 0), page)) { show(LibraryKind.Handwriting) }

            assertEquals(listOf(page.uid), library.sources.map { it.id })
            assertEquals(2, library.all.size)
        }

    @Test
    fun `removing the last of a kind shows everything again`() =
        runTest {
            val page = handwriting(day = 1)
            val notes = FakeJournalNotesRepository(listOf(photo(day = 0), page))
            val contents = fakeLibraryContents(notes)
            contents.arrangement.show(LibraryKind.Handwriting)
            assertEquals(LibraryKind.Handwriting, contents.observeArranged().first().kind)

            notes.remove(page)

            val library = contents.observeArranged().first()
            assertNull(library.kind)
            assertEquals(1, library.sources.size)
        }

    @Test
    fun `places go from the most to the fewest and what has none comes last`() =
        runTest {
            val notes =
                listOf(
                    photo(day = 0, home),
                    photo(day = 1, beach),
                    handwriting(day = 2, beach),
                    photo(day = 3),
                    photo(day = 4),
                    photo(day = 5),
                )
            val library = library(notes) { arrangeBy(LibraryOrder.Place) }

            assertEquals(listOf("Ocean Beach", "Home", null).map(LibraryGroupTitle::Place), library.groups.map { it.title })
            assertEquals(
                listOf(notes[2].uid, notes[1].uid),
                library.groups
                    .first()
                    .sources
                    .map { it.id },
            )
        }

    @Test
    fun `without a single place it stays by date`() =
        runTest {
            val library = library(listOf(photo(day = 0))) { arrangeBy(LibraryOrder.Place) }

            assertEquals(LibraryOrder.Date, library.order)
            assertFalse(library.hasPlaces)
        }

    @Test
    fun `postcards and carousels are among the photos on the day they were made`() =
        runTest {
            val notes = listOf(photo(day = 0), photo(day = 2))
            val postcard = fakeCanvas(START + 1.days)
            val library = library(notes, flowOf(listOf(postcard)))

            assertEquals(listOf(notes[1].uid, postcard.id, notes[0].uid), library.sources.map { it.id })
            assertEquals(listOf(LibraryKind.Photo, LibraryKind.Canvas), library.kinds)

            val only = library(notes, flowOf(listOf(postcard))) { show(LibraryKind.Canvas) }
            assertEquals(listOf(postcard.id), only.sources.map { it.id })
        }

    @Test
    fun `a postcard is at the place of its first photo that has one`() =
        runTest {
            val photos = listOf(photo(day = 0), photo(day = 1, beach))
            val postcard = fakeCanvas(START + 2.days, photosOf = photos.map { it.uid })
            val library = library(photos, flowOf(listOf(postcard))) { arrangeBy(LibraryOrder.Place) }

            assertEquals(LibraryGroupTitle.Place("Ocean Beach"), library.groups.first().title)
            assertEquals(
                listOf(postcard.id, photos[1].uid),
                library.groups
                    .first()
                    .sources
                    .map { it.id },
            )
        }

    @Test
    fun `the rest is shown when postcards can't be read`() =
        runTest {
            val library = library(listOf(photo(day = 0)), flow { error("The database is broken") })

            assertEquals(1, library.sources.size)
        }

    @Test
    fun `stickers are among the photos on the day they were made`() =
        runTest {
            val notes = listOf(photo(day = 0), photo(day = 2))
            val sticker = fakeSticker(START + 1.days, photoUri = "photo-0")
            val library = library(notes, stickers = flowOf(listOf(sticker)))

            assertEquals(listOf(notes[1].uid, sticker.id, notes[0].uid), library.sources.map { it.id })
            assertEquals(listOf(LibraryKind.Photo, LibraryKind.Sticker), library.kinds)

            val only = library(notes, stickers = flowOf(listOf(sticker))) { show(LibraryKind.Sticker) }
            assertEquals(listOf(sticker.id), only.sources.map { it.id })
        }

    @Test
    fun `a sticker is at the place of its photo even after that photo is gone`() =
        runTest {
            val taken = photo(day = 0, beach)
            val fromPhoto = fakeSticker(START + 1.days, photoUri = "photo-0")
            val fromGonePhoto = fakeSticker(START + 2.days, photoUri = "gone", place = StickerPlace(Uuid.random(), "Home"))
            val library = library(listOf(taken), stickers = flowOf(listOf(fromPhoto, fromGonePhoto))) { arrangeBy(LibraryOrder.Place) }

            assertEquals(listOf("Ocean Beach", "Home").map(LibraryGroupTitle::Place), library.groups.map { it.title })
            assertEquals(listOf(fromPhoto.id, taken.uid, fromGonePhoto.id), library.sources.map { it.id })
        }

    @Test
    fun `the rest is shown when stickers can't be read`() =
        runTest {
            val library = library(listOf(photo(day = 0)), stickers = flow { error("The database is broken") })

            assertEquals(1, library.sources.size)
        }

    private suspend fun library(
        notes: List<JournalNote>,
        canvases: Flow<List<CanvasCover>> = flowOf(emptyList()),
        stickers: Flow<List<Sticker>> = flowOf(emptyList()),
        arrange: suspend LibraryArrangement.() -> Unit = {},
    ): ArrangedLibrary {
        val contents = fakeLibraryContents(FakeJournalNotesRepository(notes), canvases = canvases, stickers = stickers)
        contents.arrangement.arrange()
        return contents.observeArranged().first()
    }

    private fun photo(
        day: Int,
        location: NoteLocation? = null,
    ) = JournalNote.Image(creationTimestamp = START + day.days, lastUpdated = START, mediaRef = "photo-$day", location = location)

    private fun video(day: Int) = JournalNote.Video(creationTimestamp = START + day.days, lastUpdated = START, mediaRef = "video-$day")

    private fun handwriting(
        day: Int,
        location: NoteLocation? = null,
    ) = JournalNote.Handwriting(
        creationTimestamp = START + day.days,
        lastUpdated = START,
        document = HandwritingDocument(),
        location = location,
    )

    private companion object {
        val START = Instant.parse("2026-10-05T12:00:00Z")
    }
}
