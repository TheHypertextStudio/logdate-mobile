@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryPhotoSize
import app.logdate.ui.LocalSharedTransitionScope
import app.logdate.ui.common.ContextMenuItem
import app.logdate.ui.common.MultiSelectState
import app.logdate.ui.common.isSelectionClick
import app.logdate.ui.common.rememberMultiSelectState
import app.logdate.ui.motion.ContentSwap
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.library_bigger_photos
import logdate.client.feature.library.generated.resources.library_pick
import logdate.client.feature.library.generated.resources.library_smaller_photos
import logdate.client.feature.library.generated.resources.library_unpick
import logdate.client.feature.library.generated.resources.make_sticker
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * Everything in the Library by month or place, each in its own shape, in rows that fill the width.
 *
 * Pinching makes photos bigger or smaller. Ctrl or Cmd does the same with the scroll wheel and with
 * plus and minus, and each title offers it to screen readers. What is under the fingers or
 * the pointer stays there.
 *
 * Holding an item picks it. Once something is picked, a tap picks or unpicks instead of opening.
 * With a mouse, Ctrl+click or Cmd+click does the same at any time, and so does the right-click menu.
 * Dragging a picked item to another app takes every picked item along, in the order they were picked.
 * Postcards and carousels only open.
 *
 * @param multiSelectState What is picked. The caller shows what can be done with it.
 * @param bottomClearance The height of anything floating over the bottom of the grid. The grid ends
 *   that much later, and an item picked from under it scrolls clear.
 * @param onPhotoSizeChange Asks for another [photoSize]. The caller keeps the choice.
 * @param openItem The item open beside the grid. It is outlined, and scrolls into view when it changes.
 * @param itemToShow An item, or an entry that holds one, to scroll to as soon as it is in the grid.
 * @param onItemShown Called once [itemToShow] is in view.
 * @param shrinksWhenFast Whether photos shrink to months and years while someone scrolls fast.
 */
@Composable
fun MediaThumbnailGrid(
    groups: List<LibraryGridGroup>,
    onItemClick: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
    multiSelectState: MultiSelectState = rememberMultiSelectState(),
    bottomClearance: Dp = 0.dp,
    photoSize: LibraryPhotoSize = LibraryPhotoSize.Medium,
    onPhotoSizeChange: (LibraryPhotoSize) -> Unit = {},
    openItem: Uuid? = null,
    itemToShow: Uuid? = null,
    onItemShown: (Uuid) -> Unit = {},
    shrinksWhenFast: Boolean = true,
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    val place = remember { PhotoGridPlace() }
    val changeSize = { step: PhotoSizeStep, at: Offset? ->
        val next = if (step == PhotoSizeStep.Bigger) photoSize.bigger else photoSize.smaller
        if (next != photoSize) {
            place.hold(at)
            onPhotoSizeChange(next)
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().photoSizeInput(changeSize)) {
        val rowWidth = constraints.maxWidth
        val panelWidth = maxWidth
        val panelHeight = maxHeight
        ContentSwap(targetState = photoSize, modifier = Modifier.fillMaxSize(), label = "LibraryPhotoSize") { shownSize ->
            val density = LocalDensity.current
            val tiles =
                remember(groups, rowWidth, panelHeight, shownSize, density) {
                    with(density) {
                        groups.tileSizes(rowWidth, shownSize.rowHeight(panelWidth, panelHeight).roundToPx(), PhotoGap.roundToPx())
                    }
                }
            // Only the size on its way in takes part in opening a photo, or each photo would be there twice.
            val sharedTransition = LocalSharedTransitionScope.current.takeIf { shownSize == photoSize }
            CompositionLocalProvider(LocalSharedTransitionScope provides sharedTransition) {
                val gridState = place.rememberGridState(tiles, isShown = shownSize == photoSize)
                FastScrollZoom(
                    groups = groups,
                    photoHeight = shownSize.rowHeight(panelWidth, panelHeight),
                    gridState = gridState,
                    tileHeight = { tiles[it]?.height ?: 0 },
                    enabled = shrinksWhenFast,
                ) {
                    MediaThumbnailGridPane(
                        groups = groups,
                        tiles = tiles,
                        rowWidth = rowWidth,
                        gridState = gridState,
                        onItemClick = onItemClick,
                        multiSelectState = multiSelectState,
                        modifier = Modifier.fillMaxSize(),
                        bottomClearance = bottomClearance,
                        openItem = openItem,
                        itemToShow = itemToShow.takeIf { shownSize == photoSize },
                        onItemShown = onItemShown,
                        onMakeSticker = onMakeSticker,
                        titleActions =
                            titleActions(
                                onBigger = { changeSize(PhotoSizeStep.Bigger, null) }.takeIf { photoSize.bigger != photoSize },
                                onSmaller = { changeSize(PhotoSizeStep.Smaller, null) }.takeIf { photoSize.smaller != photoSize },
                            ),
                    )
                }
            }
        }
    }
}

/** The size of every item's tile, by item id. Each group starts a new row. */
private fun List<LibraryGridGroup>.tileSizes(
    rowWidth: Int,
    rowHeight: Int,
    gap: Int,
): Map<Uuid, PhotoTileSize> =
    buildMap {
        this@tileSizes.forEach { group ->
            val sizes = layOutPhotoRows(group.items.map { it.shape }, rowWidth, rowHeight, gap)
            group.items.forEachIndexed { index, item -> put(item.uid, sizes[index]) }
        }
    }

@Composable
private fun titleActions(
    onBigger: (() -> Unit)?,
    onSmaller: (() -> Unit)?,
): List<CustomAccessibilityAction> {
    val bigger = stringResource(Res.string.library_bigger_photos)
    val smaller = stringResource(Res.string.library_smaller_photos)
    return listOfNotNull(
        onBigger?.let { change -> CustomAccessibilityAction(bigger) { true.also { change() } } },
        onSmaller?.let { change -> CustomAccessibilityAction(smaller) { true.also { change() } } },
    )
}

@Composable
private fun MediaThumbnailGridPane(
    groups: List<LibraryGridGroup>,
    tiles: Map<Uuid, PhotoTileSize>,
    rowWidth: Int,
    gridState: LazyGridState,
    onItemClick: (Uuid) -> Unit,
    multiSelectState: MultiSelectState,
    modifier: Modifier = Modifier,
    bottomClearance: Dp = 0.dp,
    titleActions: List<CustomAccessibilityAction> = emptyList(),
    openItem: Uuid? = null,
    itemToShow: Uuid? = null,
    onItemShown: (Uuid) -> Unit = {},
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    KeepInView(openItem, groups, tiles, rowWidth, gridState)
    ShowOnce(itemToShow, groups, tiles, gridState, onItemShown)
    val windowInfo = LocalWindowInfo.current
    val clearance = rememberGridClearance(bottomClearance, gridState, multiSelectState)
    val pickLabel = stringResource(Res.string.library_pick)
    val unpickLabel = stringResource(Res.string.library_unpick)
    val pickedUris =
        remember(groups, multiSelectState.selectedIds) {
            val uris = groups.flatMap { it.items }.filter { it.uri.isNotEmpty() }.associate { it.uid.toString() to it.uri }
            multiSelectState.selectedIds.mapNotNull(uris::get)
        }
    val makeStickerLabel = stringResource(Res.string.make_sticker)
    LazyVerticalGrid(
        // One column for each pixel, so a tile can span exactly as wide as its photo.
        columns = GridCells.Fixed(rowWidth.coerceAtLeast(1)),
        modifier = modifier,
        state = gridState,
        contentPadding = PaddingValues(bottom = clearance),
        verticalArrangement = Arrangement.spacedBy(PhotoGap),
    ) {
        groups.forEach { group ->
            item(
                key = "header-${group.title}",
                span = { GridItemSpan(maxLineSpan) },
            ) {
                LibraryGroupHeader(title = group.title, actions = titleActions)
            }
            items(
                items = group.items,
                key = { it.uid },
                span = { GridItemSpan(tiles.getValue(it.uid).slot) },
            ) { item ->
                val id = item.uid.toString()
                val isPicked = multiSelectState.isSelected(id)
                val tile = tiles.getValue(item.uid)
                MediaThumbnailItem(
                    item = item,
                    onItemClick = { uid ->
                        val picks = multiSelectState.hasSelection || windowInfo.keyboardModifiers.isSelectionClick()
                        if (item.canBePicked && picks) {
                            multiSelectState.toggle(id)
                        } else {
                            onItemClick(uid)
                        }
                    },
                    contextMenuItems =
                        listOf(ContextMenuItem(if (isPicked) unpickLabel else pickLabel) { multiSelectState.toggle(id) })
                            .takeIf { item.canBePicked }
                            .orEmpty() + stickerMenuItems(item, makeStickerLabel, onMakeSticker),
                    isSelected = isPicked,
                    modifier = Modifier.tileSize(tile),
                    isPicking = multiSelectState.hasSelection,
                    isOpen = item.uid == openItem,
                    onItemHold = { _: Uuid -> multiSelectState.select(id) }.takeIf { item.canBePicked },
                    draggedUris = if (isPicked) pickedUris else listOf(item.uri),
                    shorterSidePx = minOf(tile.width, tile.height),
                )
            }
        }
    }
}

/**
 * Scrolls to [openItem] when it changes or the grid changes width. Photos arriving in the Library
 * never move the grid, except the ones the person just added, which [ShowOnce] scrolls to.
 */
@Composable
private fun KeepInView(
    openItem: Uuid?,
    groups: List<LibraryGridGroup>,
    tiles: Map<Uuid, PhotoTileSize>,
    rowWidth: Int,
    gridState: LazyGridState,
) {
    val latestGroups by rememberUpdatedState(groups)
    val latestTiles by rememberUpdatedState(tiles)
    LaunchedEffect(openItem, rowWidth) {
        if (openItem != null) gridState.scrollIntoView(openItem, latestGroups, latestTiles)
    }
}

/** Scrolls to the photo with the id [itemToShow], or whose entry has it, once it is in the grid. */
@Composable
private fun ShowOnce(
    itemToShow: Uuid?,
    groups: List<LibraryGridGroup>,
    tiles: Map<Uuid, PhotoTileSize>,
    gridState: LazyGridState,
    onItemShown: (Uuid) -> Unit,
) {
    val item =
        remember(itemToShow, groups) {
            itemToShow?.let { id -> groups.firstNotNullOfOrNull { group -> group.items.find { it.uid == id || id in it.noteIds } }?.uid }
        }
    val latestGroups by rememberUpdatedState(groups)
    val latestTiles by rememberUpdatedState(tiles)
    LaunchedEffect(itemToShow, item) {
        if (itemToShow == null || item == null) return@LaunchedEffect
        gridState.scrollIntoView(item, latestGroups, latestTiles)
        onItemShown(itemToShow)
    }
}

/** Scrolls until [item] is in the middle, unless all of it is on screen already. */
private suspend fun LazyGridState.scrollIntoView(
    item: Uuid,
    groups: List<LibraryGridGroup>,
    tiles: Map<Uuid, PhotoTileSize>,
) {
    val height = tiles[item]?.height ?: return
    // The grid has not been measured with these tiles yet when it has only just changed.
    withFrameNanos {}
    val layout = layoutInfo
    val shown = layout.visibleItemsInfo.firstOrNull { it.key == item }
    val top = shown?.offset?.y
    if (top != null && top >= layout.viewportStartOffset && top + height <= layout.viewportEndOffset) return
    val centered = (height - (layout.viewportEndOffset - layout.viewportStartOffset)) / 2
    val keys = groups.flatMap { group -> listOf(null) + group.items.map { it.uid } }
    animateScrollToItem(keys.indexOf(item), centered)
}

/** Draws a tile at [tile]'s size at the start of its slot, which also holds the gap after it. */
private fun Modifier.tileSize(tile: PhotoTileSize): Modifier =
    layout { measurable, _ ->
        val placeable = measurable.measure(Constraints.fixed(tile.width, tile.height))
        layout(tile.slot, tile.height) { placeable.placeRelative(0, 0) }
    }

/** Remembers which photo is where, so it stays there when photos change size. */
private class PhotoGridPlace {
    private var shownGrid: LazyGridState? = null
    private var held: HeldItem? = null

    /** Holds on to the photo at [point], or to whatever is at the top when there is no point. */
    fun hold(point: Offset?) {
        val visible = shownGrid?.layoutInfo?.visibleItemsInfo ?: return
        held =
            if (point == null) {
                visible.firstOrNull()?.let { top -> HeldItem(top.key, top.index, pointInItem = 0f, y = top.offset.y.toFloat()) }
            } else {
                visible
                    .filter { it.key is Uuid }
                    .minByOrNull { (Rect(it.offset.toOffset(), it.size.toSize()).center - point).getDistanceSquared() }
                    ?.let { photo ->
                        val pointInPhoto = (point.y - photo.offset.y) / photo.size.height.coerceAtLeast(1)
                        HeldItem(photo.key, photo.index, pointInPhoto.coerceIn(0f, 1f), point.y)
                    }
            }
    }

    /** The scroll state for a grid laid out as [tiles], which starts with the held item in its place. */
    @Composable
    fun rememberGridState(
        tiles: Map<Uuid, PhotoTileSize>,
        isShown: Boolean,
    ): LazyGridState {
        val start = remember { held?.let { it.index to it.scrollOffsetFor(tiles[it.key]) } }
        val gridState = rememberLazyGridState(start?.first ?: 0, start?.second ?: 0)
        SideEffect { if (isShown) shownGrid = gridState }
        return gridState
    }

    private class HeldItem(
        val key: Any,
        val index: Int,
        val pointInItem: Float,
        val y: Float,
    ) {
        fun scrollOffsetFor(tile: PhotoTileSize?): Int = (pointInItem * (tile?.height ?: 0) - y).roundToInt()
    }
}

/** The space between photos, in both directions. */
private val PhotoGap = 4.dp

/**
 * The space to leave at the end of the grid for [target], which grows and shrinks smoothly so items
 * at the end never jump. Once it has settled, the item just picked scrolls out from under what
 * floats there.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun rememberGridClearance(
    target: Dp,
    gridState: LazyGridState,
    multiSelectState: MultiSelectState,
): Dp {
    val clearance = remember { Animatable(target, Dp.VectorConverter) }
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Dp>()
    val density = LocalDensity.current
    LaunchedEffect(target) {
        clearance.animateTo(target, spec)
        if (target == 0.dp) return@LaunchedEffect
        val picked =
            gridState.layoutInfo.visibleItemsInfo.firstOrNull { (it.key as? Uuid)?.toString() == multiSelectState.lastSelectedId }
                ?: return@LaunchedEffect
        val visibleEnd = gridState.layoutInfo.viewportEndOffset - with(density) { target.toPx() }
        val covered = picked.offset.y + picked.size.height - visibleEnd
        if (covered > 0f) gridState.animateScrollBy(covered)
    }
    return clearance.value
}
