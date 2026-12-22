package app.logdate.feature.library.ui.components

import androidx.compose.ui.unit.dp
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryGroupTitle
import app.logdate.feature.library.ui.LibraryMediaItem
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class OverviewLayoutTest {
    private val december = group(YearMonth(2026, 12), 10)
    private val november = group(YearMonth(2026, 11), 7)
    private val lastYear = group(YearMonth(2025, 11), 5)
    private val groups = listOf(december, november, lastYear)

    @Test
    fun `months keep their names and years join theirs`() {
        assertEquals(groups.map { it.title }, layOut(byYear = false).titles.map { it.title })
        assertEquals(listOf<Int?>(2026, 2025), layOut(byYear = true).titles.map { it.year })
    }

    @Test
    fun `places are never joined`() {
        val places = listOf("Home", "Beach").map { LibraryGridGroup(LibraryGroupTitle.Place(it), december.items) }
        assertEquals(
            listOf<LibraryGroupTitle?>(
                LibraryGroupTitle.Place("Home"),
                LibraryGroupTitle.Place("Beach"),
            ),
            layOut(places, byYear = true).titles.map {
                it.title
            },
        )
    }

    @Test
    fun `every item is there once in the order of the grid`() {
        listOf(false, true).forEach { byYear ->
            val layout = layOut(byYear = byYear)
            assertEquals(groups.flatMap { it.items }.map { it.uid }, layout.tiles.map { it.item.uid })
            assertTrue(layout.tiles.zipWithNext().all { (one, next) -> next.top > one.top || next.start >= one.start + one.width })
            assertTrue(layout.tiles.all { it.top + it.height <= layout.height && it.start + it.width <= WIDTH })
        }
    }

    @Test
    fun `only what reaches into the screen is drawn`() {
        val layout = layOut(byYear = false)
        val shown = layout.tilesIn(top = 60f, bottom = 130f)
        assertEquals(layout.tiles.filter { it.top < 130 && it.top + it.height > 60 }, shown)
        assertEquals(emptyList(), layout.tilesIn(layout.height + 1f, layout.height + 100f))
    }

    @Test
    fun `any point leads to the closest tile`() {
        val layout = layOut(byYear = false)
        layout.tiles.forEach { assertEquals(it, layout.nearest(it.start + 1f, it.centerY)) }
        assertEquals(layout.tiles.first(), layout.nearest(0f, -500f))
        assertEquals(lastYear.items.last().uid, layout.nearest(WIDTH.toFloat(), 100_000f)?.item?.uid)
        assertEquals(null, layOut(emptyList(), byYear = false).nearest(0f, 0f))
    }

    @Test
    fun `an ordinary flick keeps the photos and harder ones zoom out step by step`() {
        assertEquals(ZoomLevel.Photos, ZoomLevel.Photos.at(3_000f))
        assertEquals(ZoomLevel.Months, ZoomLevel.Photos.at(8_000f))
        assertEquals(ZoomLevel.Months, ZoomLevel.Months.at(5_000f))
        assertEquals(ZoomLevel.Years, ZoomLevel.Months.at(8_000f))
    }

    @Test
    fun `slowing down leaves years before months`() {
        assertEquals(ZoomLevel.Years, ZoomLevel.Years.at(4_000f))
        assertEquals(ZoomLevel.Months, ZoomLevel.Years.at(1_000f))
        assertEquals(ZoomLevel.Months, ZoomLevel.Months.at(0f))
    }

    @Test
    fun `rows stay readable from the smallest photos to the biggest`() {
        listOf(64.dp, 140.dp, 340.dp).forEach { photo ->
            val months = ZoomLevel.Months.rowHeight(photo)
            val years = ZoomLevel.Years.rowHeight(photo)
            assertTrue(years < months && months < photo && years >= 24.dp)
        }
    }

    private fun layOut(
        groups: List<LibraryGridGroup> = this.groups,
        byYear: Boolean,
    ) = layOutOverview(groups, byYear, rowWidth = WIDTH, rowHeight = 50, titleHeight = 40, gap = 2)

    private fun group(
        month: YearMonth,
        count: Int,
    ) = LibraryGridGroup(
        month,
        List(count) { index ->
            LibraryMediaItem(
                uid = Uuid.random(),
                uri = "photo-$index",
                isVideo = false,
                timestamp = Instant.parse("2026-12-20T12:00:00Z"),
                shape = listOf(0.75f, 1.33f, 1f, 1.78f)[index % 4],
            )
        },
    )

    private companion object {
        const val WIDTH = 300
    }
}
