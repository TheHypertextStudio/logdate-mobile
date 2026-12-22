package app.logdate.feature.postcards.memories

import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.ui.coverShape
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A finished postcard or carousel for a screen that lists it among other things.
 *
 * Two covers are equal when they would be drawn the same, which is decided without comparing everything
 * on the canvas.
 */
class CanvasCover(
    internal val document: PostcardDocument,
    stickerUris: Map<Uuid, String>,
) {
    internal val stickerUris: Map<Uuid, String> =
        document.elements
            .filterIsInstance<CanvasElement.Sticker>()
            .mapNotNull { it.stickerRef.withUri(stickerUris) }
            .toMap()

    val id: Uuid get() = document.id

    val createdAt: Instant get() = document.createdAt

    val isCarousel: Boolean get() = document.frame.format == CanvasFormat.CAROUSEL

    /** The entries or stored photos its photos came from. */
    val photoRefs: List<Uuid> = document.elements.filterIsInstance<CanvasElement.Photo>().map { it.momentRef }

    /** Width over height of its first slide. */
    val shape: Float = document.coverShape()

    override fun equals(other: Any?): Boolean =
        other is CanvasCover &&
            other.id == id &&
            other.document.modifiedAt == document.modifiedAt &&
            other.stickerUris == stickerUris

    override fun hashCode(): Int = 31 * id.hashCode() + document.modifiedAt.hashCode()
}

private fun Uuid.withUri(uris: Map<Uuid, String>): Pair<Uuid, String>? = uris[this]?.let { this to it }

/** Every postcard and carousel made so far, newest first. None while the canvas editor is turned off. */
@OptIn(ExperimentalCoroutinesApi::class)
class CanvasCovers(
    private val finished: FinishedCanvases,
    private val stickers: StickerRepository,
    private val flags: FeatureFlagStore,
) {
    fun observeAll(): Flow<List<CanvasCover>> =
        flags
            .observe(FeatureFlag.CANVAS_EDITOR)
            .distinctUntilChanged()
            .flatMapLatest { isOn ->
                if (isOn) {
                    combine(finished.observeAll(), stickers.observeStickers()) { canvases, all ->
                        val uris = all.associate { it.id to it.artwork.uri }
                        canvases.map { CanvasCover(it, uris) }
                    }
                } else {
                    flowOf(emptyList())
                }
            }.distinctUntilChanged()
}
