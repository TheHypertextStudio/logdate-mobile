package app.logdate.feature.stickers.maker

import app.logdate.client.media.InMemoryMediaManager
import app.logdate.client.media.MediaManager
import app.logdate.client.media.MediaPayload
import app.logdate.client.repository.stickers.NewSticker
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

/**
 * Until a sticker's row exists nothing counts its source photo, so deleting the entry the photo
 * belongs to can remove the photo while the sticker is being saved. The saver writes it again.
 */
class StickerSaverSourcePhotoTest {
    private val dispatcher = StandardTestDispatcher()
    private val photoBytes = byteArrayOf(1, 2, 3)
    private val mask = filledMask(8, 8, left = 2, top = 2, right = 6, bottom = 6)

    private fun draft(sourceUri: String) =
        StickerDraft(
            cutout = fixedCutout(mask),
            mask = mask,
            style = StickerStyle.Default,
            sourceUri = sourceUri,
            sourceNoteId = null,
            engineId = "fake",
        )

    /** Removes [photo] the moment the sticker is inserted, as an entry deletion that counted no other use does. */
    private fun FakeStickerRepository.deletingEntryPhoto(
        media: MediaManager,
        photo: String,
    ): StickerRepository =
        object : StickerRepository by this {
            override suspend fun createSticker(sticker: NewSticker): Sticker {
                media.deleteOwnedMedia(photo)
                return this@deletingEntryPhoto.createSticker(sticker)
            }
        }

    private suspend fun MediaManager.savePhoto(): String =
        saveMedia(MediaPayload("lake.jpg", "image/jpeg", photoBytes.size.toLong(), photoBytes))

    @Test
    fun `a source photo an entry deletion removed while saving is written again`() =
        runTest(dispatcher) {
            val media = RecordingMediaManager()
            val photo = media.savePhoto()
            val stickers = FakeStickerRepository(media)

            val saved =
                assertNotNull(
                    StickerSaver(media, stickers.deletingEntryPhoto(media, photo), FakeNotesRepository(), dispatcher).save(draft(photo)),
                )

            assertEquals(photo, saved.sourcePhoto)
            assertContentEquals(photoBytes, media.readMedia(photo).data)
        }

    @Test
    fun `a source photo written again under a new name becomes the sticker's source`() =
        runTest(dispatcher) {
            val media = UniqueNameMediaManager()
            val photo = media.savePhoto()
            val stickers = FakeStickerRepository(media)

            val saved =
                assertNotNull(
                    StickerSaver(media, stickers.deletingEntryPhoto(media, photo), FakeNotesRepository(), dispatcher).save(draft(photo)),
                )

            assertNotEquals(photo, saved.sourcePhoto)
            assertContentEquals(photoBytes, media.readMedia(saved.sourcePhoto).data)
            assertEquals(listOf(saved), stickers.stickers.value)
        }

    @Test
    fun `a copy of the source photo the sticker cannot use is removed`() =
        runTest(dispatcher) {
            val media = UniqueNameMediaManager()
            val photo = media.savePhoto()
            val stickers = FakeStickerRepository(media)
            val deletedMeanwhile =
                object : StickerRepository by stickers.deletingEntryPhoto(media, photo) {
                    override suspend fun replaceSourceMedia(
                        id: Uuid,
                        mediaRef: String,
                    ): Sticker? = null
                }

            assertNotNull(StickerSaver(media, deletedMeanwhile, FakeNotesRepository(), dispatcher).save(draft(photo)))

            assertEquals(listOf(listOf("file:///tmp/3-0-lake.jpg")), stickers.discardRequests)
            assertFalse(media.exists("file:///tmp/3-0-lake.jpg"))
        }

    @Test
    fun `a source photo already gone before saving is left as it is`() =
        runTest(dispatcher) {
            val media = RecordingMediaManager()
            val gone = "file:///tmp/gone.jpg"
            val stickers = FakeStickerRepository(media)

            val saved = assertNotNull(StickerSaver(media, stickers, FakeNotesRepository(), dispatcher).save(draft(gone)))

            assertEquals(gone, saved.sourcePhoto)
            assertEquals(listOf("sticker-cut-sha.webp", "sticker-cut-sha-mask.png"), media.savedPayloads.map { it.fileName })
        }

    @Test
    fun `a photo LogDate does not own is never read into memory`() =
        runTest(dispatcher) {
            val gallery = "content://media/external/images/media/42"
            val media = ReadRecordingMediaManager(present = setOf(gallery))
            val stickers = FakeStickerRepository(media)

            val saved = assertNotNull(StickerSaver(media, stickers, FakeNotesRepository(), dispatcher).save(draft(gallery)))

            assertEquals(gallery, saved.sourcePhoto)
            assertEquals(emptyList(), media.reads)
        }

    private val Sticker.sourcePhoto: String
        get() =
            when (val cutout = source) {
                is StickerSource.Cutout -> cutout.mediaRef
            }

    /** Reports [present] as existing, as a photo in the person's gallery does, and records every read. */
    private class ReadRecordingMediaManager(
        private val present: Set<String>,
    ) : InMemoryMediaManager() {
        val reads = mutableListOf<String>()

        override suspend fun exists(mediaId: String): Boolean = mediaId in present || super.exists(mediaId)

        override suspend fun readMedia(uri: String): MediaPayload {
            reads += uri
            return super.readMedia(uri)
        }
    }

    /** Names every file anew, as iOS does, so a photo written again lands at a new reference. */
    private class UniqueNameMediaManager : InMemoryMediaManager() {
        private var next = 0

        override suspend fun saveMedia(payload: MediaPayload): String =
            super.saveMedia(payload.copy(fileName = "${next++}-${payload.fileName}"))
    }
}
