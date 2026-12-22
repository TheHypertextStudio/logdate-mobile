package app.logdate.feature.stickers.maker

import app.logdate.client.media.MediaPayload
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.client.repository.stickers.NewSticker
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.stickers.segmentation.CutoutArtwork
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerKind
import app.logdate.shared.model.stickers.StickerPlace
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val PHOTO = "file:///photos/lake.jpg"
private val CAPTURED_AT = Instant.parse("2026-09-30T18:45:00Z")

@OptIn(ExperimentalCoroutinesApi::class)
class StickerSaverTest {
    private val dispatcher = StandardTestDispatcher()
    private val media = RecordingMediaManager()
    private val stickers = FakeStickerRepository(media)
    private val mask = filledMask(8, 8, left = 2, top = 2, right = 6, bottom = 6)

    private fun saver(notes: FakeNotesRepository = FakeNotesRepository()) = StickerSaver(media, stickers, notes, dispatcher)

    private fun draft(
        sourceNoteId: Uuid? = null,
        cutout: CutoutArtwork = fixedCutout(mask),
    ) = StickerDraft(
        cutout = cutout,
        mask = mask,
        style = StickerStyle.Default,
        sourceUri = PHOTO,
        sourceNoteId = sourceNoteId,
        engineId = "fake",
    )

    @Test
    fun `stores the artwork and a PNG mask named after the artwork digest`() =
        runTest(dispatcher) {
            val sticker = assertNotNull(saver().save(draft()))

            val (artwork, maskFile) = media.savedPayloads
            assertEquals("sticker-cut-sha.webp", artwork.fileName)
            assertEquals("image/webp", artwork.mimeType)
            assertContentEquals(fixedCutout(mask).bytes, artwork.data)
            assertEquals("sticker-cut-sha-mask.png", maskFile.fileName)
            assertEquals("image/png", maskFile.mimeType)
            assertContentEquals(MaskPng.encode(mask), maskFile.data)
            assertEquals("file:///tmp/sticker-cut-sha.webp", sticker.artwork.uri)
            assertEquals("file:///tmp/sticker-cut-sha-mask.png", sticker.maskUri)
            assertEquals(StickerKind.CUTOUT, sticker.kind)
            assertEquals(StickerSource.Cutout(mediaRef = PHOTO, noteId = null, engine = "fake"), sticker.source)
        }

    @Test
    fun `a shared file removed before the insert is written again`() =
        runTest(dispatcher) {
            val removing =
                object : StickerRepository by stickers {
                    override suspend fun createSticker(sticker: NewSticker): Sticker {
                        media.deleteOwnedMedia(sticker.artwork.uri)
                        return stickers.createSticker(sticker)
                    }
                }

            val saved = assertNotNull(StickerSaver(media, removing, FakeNotesRepository(), dispatcher).save(draft()))

            assertTrue(media.exists(saved.artwork.uri))
        }

    @Test
    fun `a saved sticker is reported saved even when restoring a removed file fails`() =
        runTest(dispatcher) {
            val removing =
                object : StickerRepository by stickers {
                    override suspend fun createSticker(sticker: NewSticker): Sticker {
                        media.deleteOwnedMedia(sticker.artwork.uri)
                        media.failOnSaveNumber = 3
                        return stickers.createSticker(sticker)
                    }
                }

            val saved = assertNotNull(StickerSaver(media, removing, FakeNotesRepository(), dispatcher).save(draft()))

            assertEquals(listOf(saved), stickers.stickers.value)
            assertTrue(stickers.discardRequests.isEmpty())
        }

    @Test
    fun `a cancelled save removes only the files it wrote that nothing else uses`() =
        runTest(dispatcher) {
            val earlierPhoto = media.saveMedia(MediaPayload("photo.jpg", "image/jpeg", 1, byteArrayOf(1)))
            stickers.filesInUse += "file:///tmp/sticker-cut-sha.webp"
            val inserting = CompletableDeferred<Unit>()
            val parked =
                object : StickerRepository by stickers {
                    override suspend fun createSticker(sticker: NewSticker): Sticker {
                        inserting.complete(Unit)
                        awaitCancellation()
                    }
                }
            val save = launch { StickerSaver(media, parked, FakeNotesRepository(), dispatcher).save(draft()) }
            inserting.await()

            save.cancelAndJoin()

            assertEquals(
                listOf(listOf("file:///tmp/sticker-cut-sha.webp", "file:///tmp/sticker-cut-sha-mask.png")),
                stickers.discardRequests,
            )
            assertEquals(setOf("file:///tmp/sticker-cut-sha-mask.png"), media.deletedOwnedMediaUris)
            assertTrue(media.exists(earlierPhoto))
        }

    @Test
    fun `a PNG cutout from iOS is stored as PNG`() =
        runTest(dispatcher) {
            saver().save(draft(cutout = fixedCutout(mask, mimeType = "image/png")))

            val artwork = media.savedPayloads.first()
            assertEquals("sticker-cut-sha.png", artwork.fileName)
            assertEquals("image/png", artwork.mimeType)
        }

    @Test
    fun `copies when and where the source note was captured`() =
        runTest(dispatcher) {
            val place = NotePlace(id = Uuid.random(), name = "Lake Merritt", latitude = 37.80, longitude = -122.26)
            val note = photoNote(NoteLocation(place = place))

            val sticker = assertNotNull(saver(FakeNotesRepository(listOf(note))).save(draft(sourceNoteId = note.uid)))

            assertEquals(CAPTURED_AT, sticker.sourceCapturedAt)
            assertEquals(StickerPlace(id = place.id, name = "Lake Merritt"), sticker.sourcePlace)
            assertEquals(note.uid, (sticker.source as StickerSource.Cutout).noteId)
        }

    @Test
    fun `a note without a named place records only when it was captured`() =
        runTest(dispatcher) {
            val note = photoNote(NoteLocation(coordinates = NoteCoordinates(latitude = 37.80, longitude = -122.26)))

            val sticker = assertNotNull(saver(FakeNotesRepository(listOf(note))).save(draft(sourceNoteId = note.uid)))

            assertEquals(CAPTURED_AT, sticker.sourceCapturedAt)
            assertNull(sticker.sourcePlace)
        }

    @Test
    fun `a photo outside any note records no moment`() =
        runTest(dispatcher) {
            val sticker = assertNotNull(saver().save(draft()))

            assertNull(sticker.sourceCapturedAt)
            assertNull(sticker.sourcePlace)
        }

    @Test
    fun `a failed note lookup still saves the sticker`() =
        runTest(dispatcher) {
            val notes = FakeNotesRepository().apply { failLookups = true }

            val sticker = assertNotNull(saver(notes).save(draft(sourceNoteId = Uuid.random())))

            assertNull(sticker.sourceCapturedAt)
        }

    @Test
    fun `a failed insert removes the files it wrote`() =
        runTest(dispatcher) {
            stickers.failNextCreate = true

            assertNull(saver().save(draft()))

            assertEquals(
                setOf("file:///tmp/sticker-cut-sha.webp", "file:///tmp/sticker-cut-sha-mask.png"),
                media.deletedOwnedMediaUris,
            )
        }

    @Test
    fun `a failed insert leaves artwork another sticker already uses`() =
        runTest(dispatcher) {
            stickers.failNextCreate = true
            stickers.filesInUse += "file:///tmp/sticker-cut-sha.webp"

            assertNull(saver().save(draft()))

            assertEquals(setOf("file:///tmp/sticker-cut-sha-mask.png"), media.deletedOwnedMediaUris)
        }

    @Test
    fun `a failed mask write removes the artwork`() =
        runTest(dispatcher) {
            media.failOnSaveNumber = 2

            assertNull(saver().save(draft()))

            assertEquals(setOf("file:///tmp/sticker-cut-sha.webp"), media.deletedOwnedMediaUris)
            assertTrue(stickers.created.isEmpty())
        }

    @Test
    fun `artwork without a digest still gets a unique matching file pair`() =
        runTest(dispatcher) {
            saver().save(draft(cutout = fixedCutout(mask, sha256 = "")))

            val (artwork, maskFile) = media.savedPayloads
            assertNotEquals("sticker-.webp", artwork.fileName)
            assertEquals(artwork.fileName.removeSuffix(".webp") + "-mask.png", maskFile.fileName)
        }

    private fun photoNote(location: NoteLocation) =
        JournalNote.Image(
            uid = Uuid.random(),
            creationTimestamp = CAPTURED_AT,
            lastUpdated = CAPTURED_AT,
            mediaRef = PHOTO,
            location = location,
        )
}
