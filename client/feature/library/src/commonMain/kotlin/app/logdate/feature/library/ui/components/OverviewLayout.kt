package app.logdate.feature.library.ui.components

import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryGroupTitle
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.ui.media.grid.layOutPhotoRows
import kotlin.uuid.Uuid

/** Where one item is drawn, in pixels from the start and the top of the overview it is in. */
internal class OverviewTile(
    val item: LibraryMediaItem,
    /** The month or place the item is under in the grid. */
    val group: LibraryGroupTitle,
    val start: Int,
    val top: Int,
    val width: Int,
    val height: Int,
) {
    val centerY: Float get() = top + height / 2f
}

/** The name of a group of tiles and where it is drawn. A whole year has [year] instead of a [title]. */
internal class OverviewTitle(
    val title: LibraryGroupTitle?,
    val year: Int?,
    val top: Int,
)

/** The whole Library drawn small: every item's tile, in the grid's order, and the names above them. */
internal class OverviewLayout(
    val tiles: List<OverviewTile>,
    val titles: List<OverviewTitle>,
    val height: Int,
) {
    private val positions: Map<Uuid, Int> =
        HashMap<Uuid, Int>(tiles.size).apply {
            tiles.forEachIndexed { index, tile -> put(tile.item.uid, index) }
        }

    fun positionOf(item: Uuid): Int? = positions[item]

    fun tileOf(item: Uuid): OverviewTile? = positionOf(item)?.let(tiles::get)

    /** The tiles that reach into the part from [top] to [bottom]. */
    fun tilesIn(
        top: Float,
        bottom: Float,
    ): List<OverviewTile> {
        // Tiles of one row share a top, and rows go down in order, so their ends do too.
        val from = tiles.firstIndexWhere { it.top + it.height > top }
        val to = tiles.firstIndexWhere { it.top >= bottom }
        return if (from < to) tiles.subList(from, to) else emptyList()
    }

    /** The tile nearest to a point, by row first. Null only when there are none. */
    fun nearest(
        start: Float,
        y: Float,
    ): OverviewTile? {
        val below = tiles.firstIndexWhere { it.top + it.height > y }.coerceAtMost(tiles.lastIndex)
        val row = tiles.getOrNull(below) ?: return null
        val above = tiles.getOrNull(tiles.firstIndexWhere { it.top >= row.top } - 1)
        val top = if (above != null && y - (above.top + above.height) < row.top - y) above.top else row.top
        return tiles
            .subList(tiles.firstIndexWhere { it.top >= top }, tiles.firstIndexWhere { it.top > top })
            .minByOrNull { tile -> maxOf(tile.start - start, start - (tile.start + tile.width), 0f) }
    }
}

/**
 * Lays out all of [groups] in rows of about [rowHeight], in the same order as the grid.
 *
 * @param byYear Whether the months of one year run on under the year's name. Places keep their own names.
 * @param titleHeight The room each name takes.
 */
internal fun layOutOverview(
    groups: List<LibraryGridGroup>,
    byYear: Boolean,
    rowWidth: Int,
    rowHeight: Int,
    titleHeight: Int,
    gap: Int,
): OverviewLayout {
    val tiles = ArrayList<OverviewTile>(groups.sumOf { it.items.size })
    val titles = mutableListOf<OverviewTitle>()
    var top = 0
    val sections = if (byYear) groups.runsOf { (it.title as? LibraryGroupTitle.Month)?.month?.year ?: it.title } else groups.map(::listOf)
    sections.forEach { section ->
        val month = section.first().title as? LibraryGroupTitle.Month
        titles +=
            if (byYear && month != null) {
                OverviewTitle(title = null, year = month.month.year, top = top)
            } else {
                OverviewTitle(title = section.first().title, year = null, top = top)
            }
        top += titleHeight
        val items = section.flatMap { group -> group.items.map { it to group.title } }
        val sizes = layOutPhotoRows(items.map { it.first.shape }, rowWidth, rowHeight, gap)
        var start = 0
        items.forEachIndexed { index, (item, title) ->
            val size = sizes[index]
            tiles += OverviewTile(item, title, start, top, size.width, size.height)
            start += size.slot
            if (start >= rowWidth) {
                start = 0
                top += size.height + gap
            }
        }
    }
    return OverviewLayout(tiles, titles, top)
}

/** Splits this into runs of neighbors with the same [key]. */
private fun <T> List<T>.runsOf(key: (T) -> Any?): List<List<T>> =
    buildList {
        var run = mutableListOf<T>()
        this@runsOf.forEach { element ->
            if (run.isNotEmpty() && key(run.last()) != key(element)) {
                add(run)
                run = mutableListOf()
            }
            run += element
        }
        if (run.isNotEmpty()) add(run)
    }

/** The index of the first element that [matches], when every one after it does too, or the size when none does. */
private inline fun <T> List<T>.firstIndexWhere(matches: (T) -> Boolean): Int {
    var low = 0
    var high = size
    while (low < high) {
        val middle = (low + high) / 2
        if (matches(this[middle])) high = middle else low = middle + 1
    }
    return low
}
