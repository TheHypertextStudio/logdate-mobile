package app.logdate.feature.postcards.fakes

import app.logdate.client.repository.stickers.NewSticker
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerKind
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * In-memory [StickerRepository] for tests.
 *
 * Pass `null` as the initial library to model a library that has not loaded yet; observers
 * receive nothing until [setStickers] is called.
 */
class FakeStickerRepository(
    initial: List<Sticker>? = emptyList(),
) : StickerRepository {
    private val stickers = MutableStateFlow(initial)

    fun setStickers(library: List<Sticker>) {
        stickers.value = library
    }

    override fun observeStickers(): Flow<List<Sticker>> = stickers.filterNotNull()

    override suspend fun createSticker(sticker: NewSticker): Sticker = error("Postcards never make stickers")

    override suspend fun discardUnsavedFiles(uris: Collection<String>) = error("Postcards never save stickers")

    override suspend fun replaceSourceMedia(
        id: Uuid,
        mediaRef: String,
    ): Sticker = error("Postcards never change stickers")
}

/** A cut-out sticker whose artwork is at [artworkUri]. */
fun testSticker(
    id: Uuid,
    artworkUri: String,
    label: String? = null,
) = Sticker(
    id = id,
    kind = StickerKind.CUTOUT,
    artwork = StickerArtwork(uri = artworkUri, sha256 = "9f2c", width = 640, height = 480),
    maskUri = null,
    source = StickerSource.Cutout(mediaRef = "file:///media/photo.jpg", engine = "manual"),
    sourceCapturedAt = null,
    sourcePlace = null,
    favorite = false,
    style = StickerStyle.Default,
    label = label,
    description = null,
    createdAt = Instant.fromEpochMilliseconds(0),
    updatedAt = Instant.fromEpochMilliseconds(0),
    syncVersion = 0,
)
