package app.logdate.feature.print.stickers

import app.logdate.feature.print.product.PrintArea
import app.logdate.feature.print.product.PrintProducts

/** A sticker and where it lies on its sheet, in inches from the top left corner. */
data class PlacedSticker(
    val item: SheetItem,
    val area: PrintArea,
)

/**
 * Lays stickers out on as few sheets as it can without moving one that already lies somewhere.
 *
 * Each goes into the first gap it fits, from the top left across and then down, so adding one never shuffles
 * the others. The finished sheets are centered.
 */
internal class SheetPacker {
    private val safe = PrintProducts.stickerSheets(1).safe
    private val filled = mutableListOf<MutableList<PlacedSticker>>()

    fun addAll(draft: StickerSheetDraft) = draft.items.forEach { add(it, draft.sticker(it), mayAddSheet = true) }

    /** Places [item], and returns whether there was room. */
    fun add(
        item: SheetItem,
        sticker: SheetSticker,
        mayAddSheet: Boolean,
    ): Boolean {
        val ratio = sticker.aspectRatio
        val width = item.size.inches * minOf(1f, ratio)
        val height = item.size.inches / maxOf(1f, ratio)
        if (filled.isEmpty()) filled += mutableListOf<PlacedSticker>()
        for (sheet in filled) {
            val area = sheet.gapFor(width, height) ?: continue
            sheet += PlacedSticker(item, area)
            return true
        }
        if (!mayAddSheet) return false
        filled += mutableListOf(PlacedSticker(item, PrintArea(safe.left, safe.top, width, height)))
        return true
    }

    private fun List<PlacedSticker>.gapFor(
        width: Float,
        height: Float,
    ): PrintArea? {
        var top = safe.top
        while (top + height <= safe.bottom + ROUNDING) {
            var left = safe.left
            while (left + width <= safe.right + ROUNDING) {
                val area = PrintArea(left, top, width, height)
                val inTheWay = find { it.area.isNear(area) } ?: return area
                left = inTheWay.area.right + GAP + ROUNDING
            }
            top += STEP
        }
        return null
    }

    fun sheets(): List<List<PlacedSticker>> =
        filled.filter { it.isNotEmpty() }.map { sheet ->
            val dx = (safe.right - sheet.maxOf { it.area.right }) / 2
            val dy = (safe.bottom - sheet.maxOf { it.area.bottom }) / 2
            sheet.map { it.copy(area = it.area.copy(left = it.area.left + dx, top = it.area.top + dy)) }
        }

    private fun PrintArea.isNear(other: PrintArea): Boolean =
        other.left < right + GAP && other.right + GAP > left && other.top < bottom + GAP && other.bottom + GAP > top

    private companion object {
        /** Room between two stickers, so each can be cut and peeled by itself. */
        const val GAP = 0.25f
        const val STEP = 0.1f
        const val ROUNDING = 0.0001f
    }
}
