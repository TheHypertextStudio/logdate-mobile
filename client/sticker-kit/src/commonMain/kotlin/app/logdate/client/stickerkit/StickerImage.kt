@file:Suppress("ktlint:standard:function-naming")

package app.logdate.client.stickerkit

import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import app.logdate.client.stickerkit.contour.OutlineCache
import app.logdate.client.stickerkit.render.ArtworkLoader
import app.logdate.client.stickerkit.render.CoilArtworkLoader
import app.logdate.client.stickerkit.render.ComputedOutline
import app.logdate.client.stickerkit.render.StickerPainter
import app.logdate.client.stickerkit.render.StickerPlaceholderPainter
import app.logdate.client.stickerkit.render.outlineToDraw
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle
import coil3.PlatformContext
import coil3.compose.LocalPlatformContext
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shows a sticker: its artwork with [style] applied at display time. The artwork (PNG or WebP)
 * loads and its die-cut outline is computed off the main thread; until both are ready, the
 * sticker's backing shape shows in a quiet surface color, and it stays when the artwork cannot be
 * loaded or its outline cannot be computed. Size it like any image: the outline,
 * tilt and shadow fit inside the bounds it is given. Artwork with an unknown size or SHA-256
 * (stickers migrated from the old table) is measured from the decoded bitmap. Artwork is decoded
 * to at most [maxArtworkEdge] pixels on its long edge and never enlarged; the outline is normalized,
 * so the drawn shape does not depend on the decoded size. Ask for fewer pixels where many small
 * stickers show at once, because each one on screen keeps its bitmap.
 */
@Composable
fun StickerImage(
    artwork: StickerArtwork,
    style: StickerStyle,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    maxArtworkEdge: Int = CoilArtworkLoader.MAX_DECODED_EDGE,
) {
    val context = LocalPlatformContext.current
    val loader = remember(context, maxArtworkEdge) { CoilArtworkLoader(context, maxArtworkEdge) }
    StickerImage(artwork, style, contentDescription, modifier, loader, maxArtworkEdge)
}

/**
 * A sticker as a painter with its artwork already loaded, for drawing it outside a composition. The
 * painter fits the whole sticker inside whatever size it is drawn at. Null when the artwork cannot be
 * loaded or its outline cannot be computed.
 */
suspend fun loadStickerPainter(
    context: PlatformContext,
    artwork: StickerArtwork,
    style: StickerStyle,
    maxArtworkEdge: Int,
): Painter? {
    val bitmap = withContext(Dispatchers.Default) { CoilArtworkLoader(context, maxArtworkEdge).load(artwork.uri) } ?: return null
    val outline =
        if (style.shape == StickerShape.DIE_CUT) {
            outlineOrNull(bitmap, artwork.outlineIdentity(maxArtworkEdge), OutlineCache.widthBucket(style.outlineWidth))
        } else {
            EmptyStickerOutline
        }
    return outline?.let { StickerPainter(bitmap, it, style) }
}

@Composable
internal fun StickerImage(
    artwork: StickerArtwork,
    style: StickerStyle,
    contentDescription: String?,
    modifier: Modifier,
    loader: ArtworkLoader,
    maxArtworkEdge: Int = CoilArtworkLoader.MAX_DECODED_EDGE,
) {
    val loaded by produceState<LoadedArtwork?>(null, artwork.uri, loader) {
        value = LoadedArtwork(artwork.uri, withContext(Dispatchers.Default) { loader.load(artwork.uri) })
    }
    val bitmap = loaded?.takeIf { it.uri == artwork.uri }?.bitmap
    val identity = remember(artwork.uri, artwork.sha256, maxArtworkEdge) { artwork.outlineIdentity(maxArtworkEdge) }
    val needsOutline = style.shape == StickerShape.DIE_CUT
    val bucket = OutlineCache.widthBucket(style.outlineWidth)
    val computed by produceState<ComputedOutline?>(null, bitmap, identity, bucket, needsOutline) {
        val source = bitmap ?: return@produceState
        if (!needsOutline) return@produceState
        value = ComputedOutline(identity, bucket, outlineOrNull(source, identity, bucket))
    }
    val outline = if (needsOutline) computed.outlineToDraw(identity, bucket) else EmptyStickerOutline
    val placeholderColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val painter =
        remember(bitmap, outline, style, artwork.width, artwork.height, placeholderColor) {
            if (bitmap != null && outline != null) {
                StickerPainter(bitmap, outline, style)
            } else {
                StickerPlaceholderPainter(artwork.width, artwork.height, style, placeholderColor)
            }
        }
    Image(painter = painter, contentDescription = contentDescription, modifier = modifier)
}

/**
 * Shows a sticker from artwork already in memory, such as the sticker maker's live preview.
 * [outline] comes from [StickerContour.compute] for die-cut stickers; other shapes ignore it.
 */
@Composable
fun StickerImage(
    bitmap: ImageBitmap,
    outline: StickerOutline,
    style: StickerStyle,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val painter = remember(bitmap, outline, style) { StickerPainter(bitmap, outline, style) }
    Image(painter = painter, contentDescription = contentDescription, modifier = modifier)
}

/**
 * What an outline read from this artwork at [maxArtworkEdge] is cached under. A small read gives a
 * coarser outline, so it never stands in for the one that a full-size sticker is drawn with.
 */
private fun StickerArtwork.outlineIdentity(maxArtworkEdge: Int): String =
    if (maxArtworkEdge >= CoilArtworkLoader.MAX_DECODED_EDGE) cacheIdentity() else "${cacheIdentity()}@$maxArtworkEdge"

private class LoadedArtwork(
    val uri: String,
    val bitmap: ImageBitmap?,
)

internal suspend fun outlineOrNull(
    source: ImageBitmap,
    identity: String,
    bucket: Int,
    cache: OutlineCache = OutlineCache.Shared,
): StickerOutline? =
    try {
        withContext(Dispatchers.Default) {
            cache.getOrCompute(identity, bucket) { source.toAlphaMask() }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Napier.e("The outline of sticker $identity could not be computed, so its placeholder stays", failure)
        null
    }
