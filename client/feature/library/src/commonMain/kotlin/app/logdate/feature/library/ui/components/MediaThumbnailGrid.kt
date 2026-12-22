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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.ui.common.ContextMenuItem
import app.logdate.ui.common.MultiSelectState
import app.logdate.ui.common.isSelectionClick
import app.logdate.ui.common.rememberMultiSelectState
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.library_pick
import logdate.client.feature.library.generated.resources.library_unpick
import logdate.client.feature.library.generated.resources.make_sticker
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

/**
 * A responsive grid of media thumbnails grouped by month.
 *
 * Holding an item picks it. Once something is picked, a tap picks or unpicks instead of opening.
 * With a mouse, Ctrl+click or Cmd+click does the same at any time, and so does the right-click menu.
 * Dragging a picked item to another app takes every picked item along, in the order they were picked.
 *
 * @param multiSelectState What is picked. The caller shows what can be done with it.
 * @param bottomClearance The height of anything floating over the bottom of the grid. The grid ends
 *   that much later, and an item picked from under it scrolls clear.
 */
@Composable
fun MediaThumbnailGrid(
    groups: List<LibraryGridGroup>,
    onItemClick: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
    multiSelectState: MultiSelectState = rememberMultiSelectState(),
    bottomClearance: Dp = 0.dp,
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        MediaThumbnailGridPane(
            groups,
            (maxWidth / 140.dp).toInt().coerceAtLeast(2),
            onItemClick,
            multiSelectState,
            Modifier.fillMaxSize(),
            bottomClearance,
            onMakeSticker,
        )
    }
}

@Composable
private fun MediaThumbnailGridPane(
    groups: List<LibraryGridGroup>,
    columnCount: Int,
    onItemClick: (Uuid) -> Unit,
    multiSelectState: MultiSelectState,
    modifier: Modifier = Modifier,
    bottomClearance: Dp = 0.dp,
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    val windowInfo = LocalWindowInfo.current
    val gridState = rememberLazyGridState()
    val clearance = rememberGridClearance(bottomClearance, gridState, multiSelectState)
    val pickLabel = stringResource(Res.string.library_pick)
    val unpickLabel = stringResource(Res.string.library_unpick)
    val pickedUris =
        remember(groups, multiSelectState.selectedIds) {
            val uris = groups.flatMap { it.items }.associate { it.uid.toString() to it.uri }
            multiSelectState.selectedIds.mapNotNull(uris::get)
        }
    val makeStickerLabel = stringResource(Res.string.make_sticker)
    LazyVerticalGrid(
        columns = GridCells.Fixed(columnCount),
        modifier = modifier,
        state = gridState,
        contentPadding = PaddingValues(bottom = clearance),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        groups.forEach { group ->
            item(
                key = "header-${group.label}",
                span = { GridItemSpan(maxLineSpan) },
            ) {
                DateGroupHeader(label = group.label)
            }
            items(
                items = group.items,
                key = { it.uid },
            ) { item ->
                val id = item.uid.toString()
                val isPicked = multiSelectState.isSelected(id)
                MediaThumbnailItem(
                    item = item,
                    onItemClick = { uid ->
                        if (multiSelectState.hasSelection || windowInfo.keyboardModifiers.isSelectionClick()) {
                            multiSelectState.toggle(id)
                        } else {
                            onItemClick(uid)
                        }
                    },
                    contextMenuItems =
                        listOf(ContextMenuItem(if (isPicked) unpickLabel else pickLabel) { multiSelectState.toggle(id) }) +
                            stickerMenuItems(item, makeStickerLabel, onMakeSticker),
                    isSelected = isPicked,
                    isPicking = multiSelectState.hasSelection,
                    onItemHold = { multiSelectState.select(id) },
                    draggedUris = if (isPicked) pickedUris else listOf(item.uri),
                )
            }
        }
    }
}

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
