package app.logdate.feature.library.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.client.stickerkit.StickerImage
import app.logdate.shared.model.stickers.Sticker

/**
 * A whole sticker on a plain ground, small enough for many to show at once. The ground is darker than
 * the Library behind it, because most stickers have a white edge.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun StickerTile(
    sticker: Sticker,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    StickerImage(
        artwork = sticker.artwork,
        style = sticker.style,
        contentDescription = contentDescription,
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(StickerMargin),
        maxArtworkEdge = TILE_ARTWORK_EDGE,
    )
}

/** The room between a sticker and the edge of its tile. */
internal val StickerMargin = 8.dp

/** Sharp in the largest tile, at a quarter of the memory of a full-size sticker. */
private const val TILE_ARTWORK_EDGE = 512
