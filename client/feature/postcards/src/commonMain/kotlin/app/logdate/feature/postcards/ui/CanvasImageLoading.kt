package app.logdate.feature.postcards.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.PostcardDocument
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/** Pictures already loaded, by address. */
class LoadedCanvasImages(
    private val pictures: Map<String, Painter>,
    private val stickerUris: Map<Uuid, String>,
) : CanvasImages {
    override fun photo(uri: String): Painter? = pictures[uri]

    override fun sticker(ref: Uuid): Painter? = stickerUris[ref]?.let(pictures::get)
}

/**
 * Loads [document]'s pictures for the screen. Each one shows up in the result as it arrives.
 *
 * @param maxPx how large to read them, which can be less where the canvas is drawn small
 */
@Composable
internal fun rememberCanvasImages(
    document: PostcardDocument,
    stickerUris: Map<Uuid, String>,
    maxPx: Int = SCREEN_PICTURE_PX,
): CanvasImages {
    val context = LocalPlatformContext.current
    val pictures = remember { mutableStateMapOf<String, Painter>() }
    val uris = remember(document.elements, stickerUris) { document.elements.pictureUris(stickerUris) }
    LaunchedEffect(uris) {
        uris.filterNot(pictures::containsKey).forEach { uri ->
            launch { loadPicture(context, uri, maxPx, forBitmap = false)?.let { pictures[uri] = it } }
        }
    }
    return remember(stickerUris) { LoadedCanvasImages(pictures, stickerUris) }
}

/** Loads every picture [elements] need to be drawn into an image file. */
internal suspend fun loadCanvasImages(
    context: PlatformContext,
    elements: List<CanvasElement>,
    stickerUris: Map<Uuid, String>,
): LoadedCanvasImages = loadAll(context, elements, stickerUris, EXPORT_PICTURE_PX, forBitmap = true)

/** Loads every picture [elements] need to be drawn small on the screen. */
internal suspend fun loadSmallCanvasImages(
    context: PlatformContext,
    elements: List<CanvasElement>,
    stickerUris: Map<Uuid, String>,
    maxPx: Int,
): LoadedCanvasImages = loadAll(context, elements, stickerUris, maxPx, forBitmap = false)

private suspend fun loadAll(
    context: PlatformContext,
    elements: List<CanvasElement>,
    stickerUris: Map<Uuid, String>,
    maxPx: Int,
    forBitmap: Boolean,
): LoadedCanvasImages =
    coroutineScope {
        val pictures =
            elements
                .pictureUris(stickerUris)
                .map { uri -> async { loadPicture(context, uri, maxPx, forBitmap)?.let { uri to it } } }
                .awaitAll()
                .filterNotNull()
                .toMap()
        LoadedCanvasImages(pictures, stickerUris)
    }

/** Width divided by height of the picture at [uri] as it is shown, or null when it can't be read. */
internal suspend fun pictureAspectRatio(
    context: PlatformContext,
    uri: String,
): Float? =
    loadPicture(context, uri, PROBE_PICTURE_PX, forBitmap = false)
        ?.intrinsicSize
        ?.takeIf { it.width > 0 && it.height > 0 }
        ?.let { it.width / it.height }

private suspend fun loadPicture(
    context: PlatformContext,
    uri: String,
    maxPx: Int,
    forBitmap: Boolean,
): Painter? {
    val request =
        ImageRequest
            .Builder(context)
            .data(uri)
            .size(maxPx)
            .apply {
                if (forBitmap) {
                    readableByBitmapCanvas()
                    // Full-size pictures are used once, and keeping them would push the screen's own out of memory.
                    memoryCachePolicy(CachePolicy.DISABLED)
                }
            }.build()
    return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.asPainter(context)
}

/** Android decodes into graphics memory by default, which an image file can't be drawn from. */
internal expect fun ImageRequest.Builder.readableByBitmapCanvas(): ImageRequest.Builder

private fun List<CanvasElement>.pictureUris(stickerUris: Map<Uuid, String>): Set<String> =
    mapNotNullTo(mutableSetOf()) { element ->
        when (element) {
            is CanvasElement.Photo -> element.mediaUri
            is CanvasElement.Sticker -> stickerUris[element.stickerRef]
            else -> null
        }
    }

private const val SCREEN_PICTURE_PX = 1440
private const val EXPORT_PICTURE_PX = 2160
private const val PROBE_PICTURE_PX = 128
