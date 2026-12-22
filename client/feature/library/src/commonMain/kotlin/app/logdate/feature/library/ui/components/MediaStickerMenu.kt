package app.logdate.feature.library.ui.components

import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.ui.common.ContextMenuItem
import kotlin.uuid.Uuid

/**
 * Context menu actions for a grid item: Make a sticker, for photos only, when stickers are offered.
 * The grid's menu opens on right-click only, because holding an item picks it; on touch screens
 * Make a sticker is reached from media detail.
 */
internal fun stickerMenuItems(
    item: LibraryMediaItem,
    label: String,
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)?,
): List<ContextMenuItem> {
    if (onMakeSticker == null || item.isVideo || item.isAudio || item.isHandwriting || item.canvas != null) return emptyList()
    return listOf(ContextMenuItem(label = label, onClick = { onMakeSticker(item.uri, item.noteIds.firstOrNull()) }))
}
