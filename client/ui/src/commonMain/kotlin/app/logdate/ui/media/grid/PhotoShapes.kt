package app.logdate.ui.media.grid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.logdate.client.media.MediaSizes
import app.logdate.client.media.MediaToMeasure
import app.logdate.client.repository.media.MediaPixelSize
import kotlinx.coroutines.delay
import org.koin.mp.KoinPlatform
import kotlin.time.Duration.Companion.milliseconds

/** Stands in for the app's own [MediaSizes] in tests and previews. */
val LocalMediaSizes = staticCompositionLocalOf<MediaSizes?> { null }

/**
 * The shapes of the photos and videos in a grid.
 *
 * @property isReady Whether the photos at the top have their shapes, or have taken too long. A grid
 *   shows itself then, so its photos don't move right after it opens.
 */
@Immutable
class PhotoShapes internal constructor(
    private val sizes: Map<String, MediaPixelSize?>,
    val isReady: Boolean,
) {
    /** Width over height of [reference], or null when it is not known, or not known yet. */
    fun shapeOf(reference: String?): Float? = sizes[reference]?.let { it.widthPx.toFloat() / it.heightPx }
}

/** Reads the shape of each of [media], the first ones first. Files already read in this app are not opened again. */
@Composable
fun rememberPhotoShapes(media: List<MediaToMeasure>): PhotoShapes {
    val sizes = LocalMediaSizes.current ?: remember { KoinPlatform.getKoinOrNull()?.getOrNull<MediaSizes>() }
    // The sizes belong to the app, so a screen either has them for as long as it shows or never does.
    if (sizes == null) return NoShapes
    val known by sizes.known.collectAsState()
    // Once a grid shows itself it stays, also while more photos load.
    var hasShown by remember(sizes, media.isEmpty()) { mutableStateOf(false) }
    LaunchedEffect(sizes) { sizes.retryUnreadable() }
    LaunchedEffect(sizes, media) {
        sizes.read(media.take(FIRST_BATCH))
        media.drop(FIRST_BATCH).chunked(LATER_BATCH).forEach { sizes.read(it) }
    }
    LaunchedEffect(sizes, media.isEmpty()) {
        delay(LONGEST_WAIT)
        hasShown = true
    }
    val isReady = hasShown || media.take(FIRST_BATCH).all { it.reference in known }
    SideEffect { if (isReady) hasShown = true }
    return remember(known, isReady) { PhotoShapes(known, isReady) }
}

private val NoShapes = PhotoShapes(emptyMap(), isReady = true)

/** About as many as fill the first screen of a large window. */
private const val FIRST_BATCH = 60

/** Each batch lays the grid out again, so later ones are larger. */
private const val LATER_BATCH = 500

private val LONGEST_WAIT = 500.milliseconds
