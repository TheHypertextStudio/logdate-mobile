@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.PhotoSpread
import app.logdate.feature.postcards.model.PostcardDocument
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.CoroutineStart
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

/** A picture on its way to the screen: a small one first, then a sharp one in its place. */
@Stable
private class ScreenPicture {
    var painter by mutableStateOf<Painter?>(null)
    var isUnavailable by mutableStateOf(false)
    val visibility = Animatable(0f)

    /** Whether there is nothing left to load. */
    var isSettled = false
}

/** Pictures that arrive while they are on screen. */
private class ScreenCanvasImages(
    private val pictures: Map<String, ScreenPicture>,
    private val stickerUris: Map<Uuid, String>,
    private val mark: Painter,
) : CanvasImages {
    override fun photo(uri: String): Painter? = pictures[uri]?.painter

    override fun sticker(ref: Uuid): Painter? = stickerUris[ref]?.let(::photo)

    override fun visibility(uri: String): Float = pictures[uri]?.visibility?.value ?: 1f

    override fun stickerVisibility(ref: Uuid): Float = stickerUris[ref]?.let(::visibility) ?: 1f

    override fun unavailableMark(uri: String): Painter? = mark.takeIf { pictures[uri]?.isUnavailable == true }
}

/**
 * Loads [document]'s pictures for the screen.
 *
 * Every photo has its place and size from the start. It fades in as soon as a small version is read, and
 * sharpens when the full one is. One that can't be read says so in its place.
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
    val pictures = remember { mutableStateMapOf<String, ScreenPicture>() }
    val uris = remember(document.elements, document.background, stickerUris) { document.pictureUris(stickerUris) }
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(uris) {
        uris.forEach { uri ->
            val picture = pictures.getOrPut(uri) { ScreenPicture() }
            if (!picture.isSettled) launch { picture.load(context, uri, maxPx, fade) }
        }
    }
    val mark = rememberVectorPainter(Icons.Outlined.BrokenImage)
    return remember(stickerUris, mark) { ScreenCanvasImages(pictures, stickerUris, mark) }
}

private suspend fun ScreenPicture.load(
    context: PlatformContext,
    uri: String,
    maxPx: Int,
    fade: FiniteAnimationSpec<Float>,
) = coroutineScope {
    // Whichever picture is first starts the fade, and the other one leaves it alone.
    val fadeIn = launch(start = CoroutineStart.LAZY) { visibility.animateTo(1f, fade) }
    val quick =
        launch {
            if (maxPx <= QUICK_PICTURE_PX) return@launch
            val small = loadPicture(context, uri, QUICK_PICTURE_PX, forBitmap = false) ?: return@launch
            if (painter == null) painter = small
            fadeIn.start()
        }
    val sharp = loadPicture(context, uri, maxPx, forBitmap = false)
    if (sharp != null) {
        painter = sharp
        fadeIn.start()
    }
    quick.join()
    isUnavailable = painter == null
    if (isUnavailable) fadeIn.cancel()
    isSettled = true
}

/** Loads every picture [document] needs to be drawn into an image file. */
internal suspend fun loadCanvasImages(
    context: PlatformContext,
    document: PostcardDocument,
    stickerUris: Map<Uuid, String>,
): LoadedCanvasImages = loadAll(context, document, stickerUris, EXPORT_PICTURE_PX, forBitmap = true)

/** Loads every picture [document] needs to be drawn small on the screen. */
internal suspend fun loadSmallCanvasImages(
    context: PlatformContext,
    document: PostcardDocument,
    stickerUris: Map<Uuid, String>,
    maxPx: Int,
): LoadedCanvasImages = loadAll(context, document, stickerUris, maxPx, forBitmap = false)

private suspend fun loadAll(
    context: PlatformContext,
    document: PostcardDocument,
    stickerUris: Map<Uuid, String>,
    maxPx: Int,
    forBitmap: Boolean,
): LoadedCanvasImages =
    coroutineScope {
        val pictures =
            document
                .pictureUris(stickerUris)
                .map { uri -> async { loadPicture(context, uri, document.sizeFor(uri, maxPx), forBitmap)?.let { uri to it } } }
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

internal suspend fun loadPicture(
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

/** One photo behind all the slides is stretched the most, so it is read larger. */
private fun PostcardDocument.sizeFor(
    uri: String,
    maxPx: Int,
): Int {
    val photo = background as? CanvasBackground.Photo
    return if (photo?.mediaUri == uri && photo.spread == PhotoSpread.ACROSS) maxPx * 2 else maxPx
}

private fun PostcardDocument.pictureUris(stickerUris: Map<Uuid, String>): Set<String> =
    buildSet {
        (background as? CanvasBackground.Photo)?.let { add(it.mediaUri) }
        elements.forEach { element ->
            when (element) {
                is CanvasElement.Photo -> add(element.mediaUri)
                is CanvasElement.Sticker -> stickerUris[element.stickerRef]?.let(::add)
                else -> Unit
            }
        }
    }

private const val SCREEN_PICTURE_PX = 1440
private const val EXPORT_PICTURE_PX = 2160

/** Small enough to read almost at once. */
private const val QUICK_PICTURE_PX = 256
private const val PROBE_PICTURE_PX = 128
