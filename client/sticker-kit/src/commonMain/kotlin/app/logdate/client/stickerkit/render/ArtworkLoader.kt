package app.logdate.client.stickerkit.render

import androidx.compose.ui.graphics.ImageBitmap
import coil3.Image
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Precision
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException

/** Decodes sticker artwork (PNG or WebP) into a bitmap whose pixels can be read. */
internal fun interface ArtworkLoader {
    suspend fun load(uri: String): ImageBitmap?
}

/**
 * Loads artwork through the app's Coil image loader. Every platform builds that loader with
 * `addLocalMedia(MediaFileResolver)`, so `logdate-media://` references, `file:` URIs and paths
 * from earlier installs resolve exactly as they do for every other image in the app, and
 * decoded artwork shares Coil's caches. [imageLoader] is replaceable only for tests.
 *
 * Artwork is decoded to at most [maxDecodedEdge] pixels on its long edge and never enlarged,
 * because the outline reads every pixel (about 5 bytes each) and stickers migrated from the
 * old table can be full-size photos. Outlines are normalized by the bitmap's width and height,
 * so a smaller bitmap draws the same shape.
 *
 * Coil reuses a cached larger decode for a smaller inexact request, which would bring back a
 * full-size bitmap that another part of the app decoded. Requests add a memory-cache key extra
 * for the cap, so they only ever share entries with each other.
 */
internal class CoilArtworkLoader(
    private val context: PlatformContext,
    private val maxDecodedEdge: Int = MAX_DECODED_EDGE,
    private val imageLoader: () -> ImageLoader = { SingletonImageLoader.get(context) },
) : ArtworkLoader {
    override suspend fun load(uri: String): ImageBitmap? {
        if (uri.isServerUrl()) return null
        val request =
            ImageRequest
                .Builder(context)
                .data(uri)
                .size(maxDecodedEdge)
                .precision(Precision.INEXACT)
                .memoryCacheKeyExtra(CAP_CACHE_KEY, maxDecodedEdge.toString())
                .forPixelAccess()
                .build()
        return when (val result = imageLoader().execute(request)) {
            is SuccessResult -> {
                result.image.toBitmapOrNull(uri)
            }

            is ErrorResult -> {
                Napier.w("Sticker artwork could not be decoded from $uri", result.throwable)
                null
            }
        }
    }

    private fun Image.toBitmapOrNull(uri: String): ImageBitmap? =
        try {
            toArtworkBitmap()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Napier.w("Sticker artwork decoded from $uri could not be turned into a bitmap", failure)
            null
        }

    /**
     * A synced sticker whose artwork has not downloaded yet points at the server's media URL. That
     * media is encrypted and needs the account's token, so it is never fetched here; the sticker shows
     * its placeholder until sync stores the file on this device.
     */
    private fun String.isServerUrl(): Boolean = startsWith("https://") || startsWith("http://")

    companion object {
        /** The longest edge, in pixels, that artwork is ever decoded to. */
        const val MAX_DECODED_EDGE: Int = 1024

        private const val CAP_CACHE_KEY = "sticker.maxDecodedEdge"
    }
}
