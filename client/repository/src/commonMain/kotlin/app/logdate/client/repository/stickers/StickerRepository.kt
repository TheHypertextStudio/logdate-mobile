package app.logdate.client.repository.stickers

import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerKind
import app.logdate.shared.model.stickers.StickerPlace
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A sticker the person just made. The repository assigns its id and times when it is saved. */
data class NewSticker(
    val kind: StickerKind,
    val artwork: StickerArtwork,
    val maskUri: String?,
    val source: StickerSource,
    val sourceCapturedAt: Instant?,
    val sourcePlace: StickerPlace?,
    val style: StickerStyle = StickerStyle.Default,
)

/** The person's stickers. */
interface StickerRepository {
    /** Observes every sticker this version can read, most recently made first. */
    fun observeStickers(): Flow<List<Sticker>>

    /** Saves [sticker], not yet a favorite, and returns it with its id and times. */
    suspend fun createSticker(sticker: NewSticker): Sticker

    /**
     * Removes files a sticker save wrote before it failed or was cancelled. A file that a saved sticker
     * uses stays.
     */
    suspend fun discardUnsavedFiles(uris: Collection<String>)

    /**
     * Points a cut-out sticker's source at [mediaRef], a copy of its photo written again after the
     * original file was removed. Returns `null` when no sticker has [id].
     */
    suspend fun replaceSourceMedia(
        id: Uuid,
        mediaRef: String,
    ): Sticker?
}
