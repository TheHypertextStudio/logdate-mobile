@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.media.grid

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/** How the app's photo grids look, wherever they are. */
object PhotoGridDefaults {
    /** The space between photos, in both directions. */
    val Gap = 4.dp

    /** About how tall a row is on a phone, where people look through their photos. */
    val Photos = 140.dp

    /** The same where they pick photos, so more of them show at once. */
    val SmallPhotos = 96.dp
}

/**
 * How tall a row of photos is in a panel of [panelWidth] by [panelHeight], when it is [onPhone] on a phone.
 *
 * Large panels get slightly bigger photos and many more of them. A phone on its side is wide but
 * short, so its photos stay the size they are upright. A row always leaves part of the next one
 * in view.
 */
fun photoRowHeight(
    onPhone: Dp,
    panelWidth: Dp,
    panelHeight: Dp,
): Dp {
    val growth = sqrt(minOf(panelWidth, panelHeight) / PHONE_WIDTH).coerceIn(1f, MOST_GROWTH)
    return (onPhone * growth).coerceAtMost(panelHeight * MOST_OF_PANEL).coerceAtLeast(SHORTEST_ROW)
}

/**
 * The app's photo grid: photos in their own shapes, in rows that fill the width.
 *
 * Use it wherever people browse or pick photos. Titles and messages go between photos with
 * [PhotoGridScope.wide], and things that aren't pictures, such as writing, with
 * [PhotoGridScope.cards]. Draw each photo with [PhotoTile] or [MediaTile]. For a few photos inside a
 * card, use [PhotoRows].
 *
 * @param photoHeight About how tall a row of photos is on a phone. Large panels show them slightly bigger.
 * @param panelHeight How tall the grid is made to look right at, where it is sometimes shorter for a while. Photos keep
 *   that size, so they don't trade places as it shrinks. By default the grid's own height.
 * @param isReady Whether photos have their shapes, from [PhotoShapes.isReady]. The grid fades in once they do.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PhotoGrid(
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    photoHeight: Dp = PhotoGridDefaults.Photos,
    panelHeight: Dp? = null,
    isReady: Boolean = true,
    content: PhotoGridScope.() -> Unit,
) {
    val visibility by animateFloatAsState(
        targetValue = if (isReady) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "PhotoGridReady",
    )
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        val rowHeight = photoRowHeight(photoHeight, maxWidth, panelHeight ?: maxHeight)
        val rows =
            with(density) {
                PhotoGridRows(
                    // Each side is rounded on its own, as the grid does.
                    width =
                        constraints.maxWidth - contentPadding.calculateStartPadding(direction).roundToPx() -
                            contentPadding.calculateEndPadding(direction).roundToPx(),
                    height = rowHeight.roundToPx(),
                    gap = PhotoGridDefaults.Gap.roundToPx(),
                )
            }
        LazyVerticalGrid(
            columns = PixelColumns,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = visibility },
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(PhotoGridDefaults.Gap),
        ) {
            PhotoGridScope(this, rows).content()
        }
    }
}

/** What goes in a [PhotoGrid], from top to bottom. */
class PhotoGridScope internal constructor(
    private val grid: LazyGridScope,
    private val rows: PhotoGridRows,
) {
    /** Something as wide as the grid, such as a title. */
    fun wide(
        key: Any,
        content: @Composable () -> Unit,
    ) = grid.item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

    /**
     * Photos, in rows of their own.
     *
     * @param shape Width over height of a photo, or null while it is not known.
     * @param tile Draws one photo. The modifier sets its size, and the number is how many pixels its
     *   shorter side has.
     */
    fun <T> photos(
        items: List<T>,
        key: (T) -> Any,
        shape: (T) -> Float?,
        tile: @Composable (item: T, modifier: Modifier, shorterSidePx: Int) -> Unit,
    ) {
        val tiles = layOutPhotoRows(items.map(shape), rows.width, rows.height, rows.gap)
        grid.itemsIndexed(
            items = items,
            key = { _, item -> key(item) },
            span = { index, _ -> GridItemSpan(tiles[index].slot.coerceAtMost(maxLineSpan)) },
        ) { index, item ->
            // The grid can still draw a photo that was just taken out of it.
            tiles.getOrNull(index)?.let { size -> tile(item, Modifier.photoTileSize(size), minOf(size.width, size.height)) }
        }
    }

    /**
     * Things that aren't pictures, side by side in [columns]. Each is as tall as it needs to be, and
     * the first row stands a little apart from the photos above it.
     */
    fun <T> cards(
        items: List<T>,
        key: (T) -> Any,
        columns: Int,
        card: @Composable (item: T, modifier: Modifier) -> Unit,
    ) {
        val count = columns.coerceAtLeast(1)
        val width = ((rows.width - rows.gap * (count - 1)) / count).coerceAtLeast(1)
        grid.itemsIndexed(
            items = items,
            key = { _, item -> key(item) },
            span = { index, _ ->
                val endsRow = index % count == count - 1 || index == items.lastIndex
                GridItemSpan(if (endsRow) maxCurrentLineSpan else (width + rows.gap).coerceAtMost(maxLineSpan))
            },
        ) { index, item ->
            card(item, Modifier.cardWidth(width).padding(top = if (index < count) PhotoGridDefaults.Gap else 0.dp))
        }
    }
}

/** What a grid's rows are made to fit, in pixels. */
internal data class PhotoGridRows(
    val width: Int,
    val height: Int,
    val gap: Int,
)

/** One column for each pixel, so a tile can span exactly as wide as its photo. */
private object PixelColumns : GridCells {
    override fun Density.calculateCrossAxisCellSizes(
        availableSize: Int,
        spacing: Int,
    ): List<Int> = List(availableSize.coerceAtLeast(1)) { 1 }
}

/** Draws a tile at [tile]'s size at the start of its slot, which also holds the gap after it. */
fun Modifier.photoTileSize(tile: PhotoTileSize): Modifier =
    layout { measurable, _ ->
        val placeable = measurable.measure(Constraints.fixed(tile.width, tile.height))
        layout(tile.slot, tile.height) { placeable.placeRelative(0, 0) }
    }

/** Draws a card [width] pixels wide at the start of its slot. */
private fun Modifier.cardWidth(width: Int): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(0, 0) }
    }

private val PHONE_WIDTH = 400.dp
private val SHORTEST_ROW = 64.dp
private const val MOST_GROWTH = 1.3f
private const val MOST_OF_PANEL = 0.7f
