package app.logdate.feature.library.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.painter.Painter
import app.logdate.client.stickerkit.loadStickerPainter
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.feature.postcards.ui.CanvasPainter
import app.logdate.feature.postcards.ui.loadCanvasCover
import app.logdate.feature.postcards.ui.rememberCanvasPainter
import app.logdate.ui.notes.mediaTileRequest
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * The small pictures of whatever is on screen while the Library is zoomed out.
 *
 * A few are read at a time, always one that is on screen now, so none is read for a photo that has
 * already gone by. About as many as fill a screen or two are kept.
 */
internal class OverviewPictures(
    private val context: PlatformContext,
    private val canvasPainter: () -> CanvasPainter,
) {
    private val read = mutableStateMapOf<Uuid, Painter>()

    /** Being read, or unreadable, so neither is asked for again. */
    private val claimed = mutableSetOf<Uuid>()

    operator fun get(item: Uuid): Painter? = read[item]

    /** Reads the pictures of [wanted] one after another for as long as it runs. */
    suspend fun readWhileShown(wanted: () -> List<OverviewTile>) {
        while (true) {
            val tile = snapshotFlow { wanted().firstOrNull { it.item.hasPicture && it.item.uid !in claimed } }.filterNotNull().first()
            // Another reader may have taken it since.
            if (!claimed.add(tile.item.uid)) continue
            try {
                read(tile)?.let { keep(tile.item.uid, it, wanted()) }
            } catch (e: CancellationException) {
                claimed -= tile.item.uid
                throw e
            }
        }
    }

    private suspend fun read(tile: OverviewTile): Painter? {
        val sidePx = minOf(tile.width, tile.height, LARGEST_READ)
        tile.item.canvas?.let { return loadCanvasCover(context, it, canvasPainter(), sidePx) }
        tile.item.sticker?.let { return loadStickerPainter(context, it.artwork, it.style, maxArtworkEdge = sidePx) }
        return SingletonImageLoader
            .get(context)
            .execute(mediaTileRequest(context, tile.item.uri, shorterSidePx = sidePx))
            .takeIf { it is SuccessResult }
            ?.image
            ?.asPainter(context)
    }

    private fun keep(
        item: Uuid,
        picture: Painter,
        shown: List<OverviewTile>,
    ) {
        read[item] = picture
        if (read.size <= MOST_KEPT) return
        // Letting go of one that is on screen would only read it again.
        val onScreen = shown.mapTo(HashSet()) { it.item.uid }
        val gone = read.keys.filter { it !in onScreen }
        read -= gone
        claimed -= gone
    }

    /** Lets go of every picture once the grid is back. */
    fun clear() {
        read.clear()
        claimed.clear()
    }

    private companion object {
        const val MOST_KEPT = 500

        /** Sharp enough for something that is mostly moving, and small enough to keep hundreds of. */
        const val LARGEST_READ = 160
    }
}

private val LibraryMediaItem.hasPicture: Boolean get() = !isAudio && !isHandwriting

/** Reads the pictures of [wanted] while [isActive], and keeps them until the grid has taken over again. */
@Composable
internal fun rememberOverviewPictures(
    isActive: () -> Boolean,
    wanted: () -> List<OverviewTile>,
): OverviewPictures {
    val context = LocalPlatformContext.current
    val canvasPainter by rememberUpdatedState(rememberCanvasPainter())
    val pictures = remember(context) { OverviewPictures(context) { canvasPainter } }
    val latestWanted by rememberUpdatedState(wanted)
    val shown by remember { derivedStateOf { latestWanted() } }
    val active = isActive()
    LaunchedEffect(pictures, active) {
        if (active) {
            repeat(AT_ONCE) { launch { pictures.readWhileShown { shown } } }
        } else {
            delay(FADE_OUT)
            pictures.clear()
        }
    }
    return pictures
}

private const val AT_ONCE = 6
private val FADE_OUT = 1.seconds
