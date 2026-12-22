package app.logdate.feature.print.card

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.painter.Painter
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Precision

/** The longest side a picture is loaded at: enough for the whole card at the most it can be zoomed. */
private const val PHOTO_PX = 2400

/**
 * Loads the picture at [uri], turned the right way up, or null when it can't be read.
 *
 * @param isForFile whether it will be drawn into a print file instead of onto the screen
 * @param longestSide how large it is loaded at most, in pixels
 */
internal suspend fun loadCardPhoto(
    context: PlatformContext,
    uri: String,
    isForFile: Boolean,
    longestSide: Int = PHOTO_PX,
): Painter? {
    val request =
        ImageRequest
            .Builder(context)
            .data(uri)
            .size(longestSide)
            // A small picture stays small, so its real size can be checked before it is printed.
            .precision(Precision.INEXACT)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .apply { if (isForFile) drawableIntoFile() }
            .build()
    return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.asPainter(context)
}

/** Android decodes into graphics memory by default, which a file can't be drawn from. */
internal expect fun ImageRequest.Builder.drawableIntoFile(): ImageRequest.Builder

/** The picture at [uri] for the screen. Another one stays until this one has loaded. */
@Composable
internal fun rememberCardPhoto(
    uri: String,
    longestSide: Int = PHOTO_PX,
): Painter? {
    val context = LocalPlatformContext.current
    val photo by produceState<Painter?>(null, uri, longestSide) {
        value = loadCardPhoto(context, uri, isForFile = false, longestSide)
    }
    return photo
}

/** A small copy of the picture at [uri] that its colors can be read from. */
@Composable
internal fun rememberPhotoSample(uri: String): Painter? {
    val context = LocalPlatformContext.current
    val sample by produceState<Painter?>(null, uri) { value = loadCardPhoto(context, uri, isForFile = true, SAMPLE_PX) }
    return sample
}

private const val SAMPLE_PX = 128

/** Enough for a card in a list. */
internal const val THUMB_PX = 320
