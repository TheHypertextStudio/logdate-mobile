package app.logdate.feature.print.stickers

import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

/** How large a sticker is printed. [inches] is its longer side, border included. */
@Serializable
enum class StickerSize(
    val inches: Float,
) {
    Small(1.1f),
    Medium(1.75f),
    Large(2.5f),
}

/**
 * A sticker as it looked when it was put on a sheet, so an order can still be shown after the sticker is
 * changed or deleted.
 *
 * @property name What it is called, or empty when it has no name.
 */
@Serializable
data class SheetSticker(
    val id: Uuid,
    val artwork: StickerArtwork,
    val style: StickerStyle,
    val name: String = "",
) {
    /** Its look on paper. It lies straight, casts no shadow, and always has a border to cut through. */
    val printedStyle: StickerStyle
        get() =
            style.copy(
                shadow = false,
                tilt = 0f,
                shape = if (style.shape == StickerShape.NONE) StickerShape.DIE_CUT else style.shape,
                outlineWidth = style.outlineWidth.coerceIn(NARROWEST_BORDER, WIDEST_BORDER),
            )

    /** Width divided by height, border included. Shapes other than the sticker's own are as wide as they are tall. */
    val aspectRatio: Float
        get() {
            val width = artwork.width.toFloat()
            val height = artwork.height.toFloat()
            if (printedStyle.shape != StickerShape.DIE_CUT || width <= 0f || height <= 0f) return 1f
            val border = printedStyle.outlineWidth * maxOf(width, height) * 2
            return (width + border) / (height + border)
        }

    private companion object {
        const val NARROWEST_BORDER = 0.02f
        const val WIDEST_BORDER = 0.25f
    }
}

fun Sticker.forSheet() = SheetSticker(id, artwork, style, name = label ?: description.orEmpty())

/** One printed sticker. The same sticker can be on a sheet many times. */
@Serializable
data class SheetItem(
    val id: Int,
    val sticker: Uuid,
    val size: StickerSize = StickerSize.Medium,
)

/**
 * Everything someone decides about their sticker sheets before ordering them.
 *
 * Where each sticker goes is worked out from [items], so it is the same on every device.
 *
 * @property stickers Every sticker that is used, once.
 */
@Serializable
data class StickerSheetDraft(
    val stickers: List<SheetSticker> = emptyList(),
    val items: List<SheetItem> = emptyList(),
) {
    /** The sheets these stickers fill, none while there are no stickers. */
    val sheets: List<List<PlacedSticker>> by lazy { SheetPacker().also { packer -> packer.addAll(this) }.sheets() }

    val isFull: Boolean get() = items.size >= MAX_ITEMS

    fun sticker(item: SheetItem): SheetSticker = stickers.first { it.id == item.sticker }

    /** How many times [sticker] is on the sheets. */
    fun count(sticker: Uuid): Int = items.count { it.sticker == sticker }

    fun add(
        sticker: SheetSticker,
        size: StickerSize = StickerSize.Medium,
    ): StickerSheetDraft =
        if (isFull) {
            this
        } else {
            val known = if (stickers.any { it.id == sticker.id }) stickers else stickers + sticker
            copy(stickers = known, items = items + SheetItem(nextId(), sticker.id, size))
        }

    fun resize(
        itemId: Int,
        size: StickerSize,
    ): StickerSheetDraft = copy(items = items.map { if (it.id == itemId) it.copy(size = size) else it })

    fun remove(itemId: Int): StickerSheetDraft {
        val left = items.filter { it.id != itemId }
        return copy(items = left, stickers = stickers.filter { sticker -> left.any { it.sticker == sticker.id } })
    }

    /**
     * Repeats the stickers in turn until nothing more fits, first in the middle size and then in the small one.
     * Never adds another sheet.
     *
     * @param others what to fill an empty sheet with
     */
    fun filled(others: List<SheetSticker>): StickerSheetDraft {
        val kinds = stickers.ifEmpty { others.take(KINDS_ON_AN_EMPTY_SHEET) }
        val packer = SheetPacker().also { it.addAll(this) }
        val added = mutableListOf<SheetItem>()
        for (size in listOf(StickerSize.Medium, StickerSize.Small)) {
            var misses = 0
            var turn = 0
            while (kinds.isNotEmpty() && misses < kinds.size && items.size + added.size < MAX_ITEMS) {
                val sticker = kinds[turn++ % kinds.size]
                val item = SheetItem(nextId() + added.size, sticker.id, size)
                if (packer.add(item, sticker, mayAddSheet = false)) {
                    added += item
                    misses = 0
                } else {
                    misses++
                }
            }
        }
        val used = kinds.filter { kind -> stickers.contains(kind) || added.any { it.sticker == kind.id } }
        return copy(stickers = used, items = items + added)
    }

    private fun nextId(): Int = (items.maxOfOrNull { it.id } ?: 0) + 1

    companion object {
        const val MAX_ITEMS = 60
        private const val KINDS_ON_AN_EMPTY_SHEET = 12
    }
}
