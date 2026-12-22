package app.logdate.client.stickerkit.bake

import androidx.compose.ui.graphics.ImageBitmap
import app.logdate.client.stickerkit.BakeFormat
import app.logdate.client.stickerkit.BakedSticker
import app.logdate.client.stickerkit.EmptyStickerOutline
import app.logdate.client.stickerkit.StickerBaker
import app.logdate.client.stickerkit.StickerOutline
import app.logdate.client.stickerkit.cacheIdentity
import app.logdate.client.stickerkit.contour.OutlineCache
import app.logdate.client.stickerkit.render.ArtworkLoader
import app.logdate.client.stickerkit.toAlphaMask
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Bakes through [StickerRenderer] on [dispatcher], reading and filling [cache] and sharing [outlines] with `StickerImage`.
 * Reading and writing cache files runs on [ioDispatcher], which the Koin module sets to the platform's IO dispatcher so file
 * waits do not occupy the threads that draw; it defaults to [dispatcher]. A cancelled bake stops between loading, rendering
 * and encoding, and caches nothing.
 */
internal class DefaultStickerBaker(
    private val loader: ArtworkLoader,
    private val outlines: OutlineCache,
    private val cache: BakedStickerCache,
    private val encoder: StickerImageEncoder,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ioDispatcher: CoroutineDispatcher = dispatcher,
) : StickerBaker {
    override suspend fun bake(
        artwork: StickerArtwork,
        style: StickerStyle,
        sizePx: Int,
        format: BakeFormat,
    ): BakedSticker? =
        withContext(dispatcher) {
            if (sizePx !in MIN_SIZE_PX..MAX_SIZE_PX) {
                Napier.w("Sticker ${artwork.cacheIdentity()} was not baked: $sizePx px is outside $MIN_SIZE_PX to $MAX_SIZE_PX")
                return@withContext null
            }
            val key = cache.key(artwork, style, sizePx, format)
            withContext(ioDispatcher) { cache.read(key) }?.let { return@withContext BakedSticker(it, format, sizePx, sizePx) }
            val baked = render(artwork, style, sizePx, format) ?: return@withContext null
            ensureActive()
            withContext(ioDispatcher) { cache.write(key, baked.bytes) }
            baked
        }

    private suspend fun render(
        artwork: StickerArtwork,
        style: StickerStyle,
        sizePx: Int,
        format: BakeFormat,
    ): BakedSticker? {
        val bitmap = loader.load(artwork.uri)
        if (bitmap == null) {
            Napier.w("Sticker ${artwork.cacheIdentity()} was not baked: its artwork at ${artwork.uri} could not be decoded")
            return null
        }
        currentCoroutineContext().ensureActive()
        val image = StickerRenderer.render(bitmap, outlineFor(artwork, style, bitmap), style, sizePx)
        currentCoroutineContext().ensureActive()
        val bytes = encoder.encode(image, format)
        if (bytes == null) {
            Napier.w("Sticker ${artwork.cacheIdentity()} was not baked: encoding ${format.mimeType} failed")
            return null
        }
        return BakedSticker(bytes, format, sizePx, sizePx)
    }

    private suspend fun outlineFor(
        artwork: StickerArtwork,
        style: StickerStyle,
        bitmap: ImageBitmap,
    ): StickerOutline {
        if (style.shape != StickerShape.DIE_CUT) return EmptyStickerOutline
        return outlines.getOrCompute(artwork.cacheIdentity(), OutlineCache.widthBucket(style.outlineWidth)) { bitmap.toAlphaMask() }
    }

    companion object {
        const val MIN_SIZE_PX: Int = 16
        const val MAX_SIZE_PX: Int = 4096
    }
}
