package app.logdate.feature.library.ui.components

import kotlin.math.roundToInt

/**
 * The size of one tile in a row, in pixels.
 *
 * @property slot How much of the row it takes. This counts the gap after it, or everything left in
 *   a row that ends early, so the slots of a row always add up to the row's width.
 */
internal data class PhotoTileSize(
    val width: Int,
    val height: Int,
    val slot: Int,
)

/**
 * Lays photos out in rows that fill [rowWidth], each photo in its own shape.
 *
 * Every photo in a row has the same height. A row takes photos until it is no taller than about
 * [rowHeight], so rows come out a little taller or shorter than each other. The last row keeps
 * [rowHeight] and ends early instead of stretching a few photos across the whole width.
 *
 * @param shapes Width over height for each photo, or null where it is not known yet.
 * @param gap The space between two photos in a row.
 */
internal fun layOutPhotoRows(
    shapes: List<Float?>,
    rowWidth: Int,
    rowHeight: Int,
    gap: Int,
): List<PhotoTileSize> {
    val width = rowWidth.coerceAtLeast(1)
    val target = rowHeight.coerceAtLeast(1).toFloat()
    val ratios = shapes.map { (it ?: UNKNOWN_SHAPE).coerceIn(NARROWEST_SHAPE, WIDEST_SHAPE) }

    fun heightFilling(
        ratioSum: Float,
        count: Int,
    ): Float = (width - gap * (count - 1)).coerceAtLeast(count) / ratioSum

    return buildList(ratios.size) {
        var start = 0
        var ratioSum = 0f
        ratios.forEachIndexed { index, ratio ->
            val heightWithout = if (index > start) heightFilling(ratioSum, index - start) else Float.MAX_VALUE
            val heightWith = heightFilling(ratioSum + ratio, index - start + 1)
            // This photo would squash the row, and the row is fine without it.
            if (heightWith < target * SHORTEST_ROW && heightWithout <= target * TALLEST_ROW) {
                addRow(ratios.subList(start, index), heightWithout, width, gap, fills = true)
                start = index
                ratioSum = 0f
            }
            ratioSum += ratio
            val height = heightFilling(ratioSum, index - start + 1)
            if (height <= target) {
                addRow(ratios.subList(start, index + 1), height, width, gap, fills = true)
                start = index + 1
                ratioSum = 0f
            }
        }
        if (start < ratios.size) addRow(ratios.subList(start, ratios.size), target, width, gap, fills = false)
    }
}

private fun MutableList<PhotoTileSize>.addRow(
    ratios: List<Float>,
    height: Float,
    rowWidth: Int,
    gap: Int,
    fills: Boolean,
) {
    val tileHeight = height.roundToInt().coerceAtLeast(1)
    var used = 0
    var exactEnd = 0f
    ratios.forEachIndexed { index, ratio ->
        // Rounding the running total, not each width, keeps the rounding from adding up along the row.
        exactEnd += ratio * height
        val isLast = index == ratios.lastIndex
        val end = if (isLast && fills) rowWidth else (exactEnd + gap * index).roundToInt()
        val tileWidth = (end - used).coerceAtLeast(1)
        val slot = if (isLast) (rowWidth - used).coerceAtLeast(tileWidth) else tileWidth + gap
        add(PhotoTileSize(tileWidth, tileHeight, slot))
        used += slot
    }
}

/** Square until the real shape is known. */
private const val UNKNOWN_SHAPE = 1f

/** A taller photo is cut to this, so it stays wide enough to see and to tap. */
private const val NARROWEST_SHAPE = 0.5f

/** A wider photo is cut to this, so a panorama never becomes a thin strip. */
private const val WIDEST_SHAPE = 3f

/** How far a row may be from the height asked for before it takes one photo fewer or more. */
private const val SHORTEST_ROW = 0.85f
private const val TALLEST_ROW = 1.6f
