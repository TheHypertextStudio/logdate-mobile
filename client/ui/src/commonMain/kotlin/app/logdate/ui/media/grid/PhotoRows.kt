@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.media.grid

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.photo_grid_more_description
import org.jetbrains.compose.resources.pluralStringResource

/**
 * A few photos in the rows of a [PhotoGrid], for inside a card or a list. Everything in it is
 * composed at once, so give it no more than a few dozen, or set [maxRows].
 *
 * @param photoHeight About how tall a row is.
 * @param isReady Whether photos have their shapes, from [PhotoShapes.isReady]. The rows fade in once they do.
 * @param maxRows How many rows to show. The last photo then gets how many are left out.
 * @param tile Draws one photo, whose shorter side has `shorterSidePx` pixels. `hidden` is how many
 *   photos are left out after the last one shown, and 0 for the others.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> PhotoRows(
    items: List<T>,
    key: (T) -> Any,
    shape: (T) -> Float?,
    photoHeight: Dp,
    modifier: Modifier = Modifier,
    isReady: Boolean = true,
    maxRows: Int = Int.MAX_VALUE,
    tile: @Composable (item: T, shorterSidePx: Int, hidden: Int) -> Unit,
) {
    val visibility by animateFloatAsState(
        targetValue = if (isReady) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "PhotoRowsReady",
    )
    val resizing = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    SubcomposeLayout(modifier.fillMaxWidth().animateContentSize(resizing).graphicsLayer { alpha = visibility }) { constraints ->
        val width = constraints.maxWidth
        val gap = PhotoGridDefaults.Gap.roundToPx()
        val rows = layOutPhotoRows(items.map(shape), width, photoHeight.roundToPx(), gap).inRows(width)
        val shown = rows.take(maxRows.coerceAtLeast(1))
        val shownCount = shown.sumOf { it.size }
        val placed =
            subcompose(Unit) {
                shown.flatten().forEachIndexed { index, size ->
                    val item = items[index]
                    key(key(item)) {
                        val hidden = if (index == shownCount - 1) items.size - shownCount else 0
                        tile(item, minOf(size.width, size.height), hidden)
                    }
                }
            }.zip(shown.flatten()) { measurable, size -> measurable.measure(Constraints.fixed(size.width, size.height)) }
        val height = shown.sumOf { it.first().height } + gap * (shown.size - 1).coerceAtLeast(0)
        layout(width, height) {
            var next = 0
            var top = 0
            shown.forEach { row ->
                var start = 0
                row.forEach { size ->
                    placed.getOrNull(next++)?.placeRelative(start, top)
                    start += size.slot
                }
                top += row.first().height + gap
            }
        }
    }
}

/** What a screen reader says for the photo that stands for the [hidden] ones after it. */
@Composable
fun morePhotosDescription(hidden: Int): String = pluralStringResource(Res.plurals.photo_grid_more_description, hidden, hidden)

/** Splits tiles into the rows they were laid out in, each [rowWidth] pixels wide. */
internal fun List<PhotoTileSize>.inRows(rowWidth: Int): List<List<PhotoTileSize>> {
    val rows = mutableListOf<MutableList<PhotoTileSize>>()
    var room = 0
    forEach { tile ->
        if (tile.slot > room) {
            rows += mutableListOf<PhotoTileSize>()
            room = rowWidth
        }
        rows.last() += tile
        room -= tile.slot
    }
    return rows
}
