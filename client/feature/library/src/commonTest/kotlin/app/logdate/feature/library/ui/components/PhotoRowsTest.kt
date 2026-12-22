package app.logdate.feature.library.ui.components

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Rows of photos fill the width, and every photo in them keeps its own shape. */
class PhotoRowsTest {
    private val gap = 4

    private fun rows(
        ratios: List<Float?>,
        width: Int = 1000,
        height: Int = 300,
    ): List<List<PhotoTileSize>> {
        val rows = mutableListOf<MutableList<PhotoTileSize>>()
        var room = 0
        layOutPhotoRows(ratios, rowWidth = width, rowHeight = height, gap = gap).forEach { tile ->
            if (tile.slot > room) {
                rows += mutableListOf<PhotoTileSize>()
                room = width
            }
            rows.last() += tile
            room -= tile.slot
        }
        return rows
    }

    @Test
    fun `every full row is one height and ends at the edge`() {
        val random = Random(7)
        val shapes = List(200) { listOf(0.5f, 0.75f, 1f, 1.33f, 1.78f, 3f).random(random) }

        val rows = rows(shapes)

        assertEquals(shapes.size, rows.sumOf { it.size })
        rows.forEach { row -> assertEquals(1, row.map { it.height }.distinct().size) }
        rows.dropLast(1).forEach { row ->
            assertEquals(1000, row.sumOf { it.slot })
            assertEquals(1000, row.sumOf { it.width } + gap * (row.size - 1))
        }
    }

    @Test
    fun `photos keep their shape`() {
        val shapes = listOf(0.75f, 1.33f, 1.78f, 0.56f, 1f, 1.5f, 0.75f, 0.75f)

        val tiles = layOutPhotoRows(shapes, rowWidth = 1000, rowHeight = 300, gap = gap)

        tiles.zip(shapes).forEach { (tile, shape) ->
            assertTrue(abs(tile.width - tile.height * shape) <= 4f, "$tile should be $shape wide for its height")
        }
    }

    @Test
    fun `rows stay close to the height asked for`() {
        val random = Random(11)
        val shapes = List(300) { listOf(0.56f, 0.75f, 1.33f, 1.78f).random(random) }

        rows(shapes).forEach { row -> assertTrue(row.first().height in 180..480, "a row is ${row.first().height} tall") }
    }

    @Test
    fun `the last row is not stretched to fill the width`() {
        val rows = rows(listOf(0.75f))

        assertEquals(PhotoTileSize(width = 225, height = 300, slot = 1000), rows.single().single())
    }

    @Test
    fun `a panorama is cut at three to one and a tall screenshot at one to two`() {
        val (panorama, screenshot) = layOutPhotoRows(listOf(9f, 0.2f), rowWidth = 3000, rowHeight = 300, gap = gap)

        assertEquals(900 to 300, panorama.width to panorama.height)
        assertEquals(150 to 300, screenshot.width to screenshot.height)
    }

    @Test
    fun `a photo whose shape is not known yet is square`() {
        val tile = layOutPhotoRows(listOf(null), rowWidth = 1000, rowHeight = 300, gap = gap).single()

        assertEquals(300 to 300, tile.width to tile.height)
    }

    @Test
    fun `a panel with no room yet still lays out`() {
        assertEquals(3, layOutPhotoRows(listOf(1f, 1f, 1f), rowWidth = 0, rowHeight = 300, gap = gap).size)
        assertEquals(3, layOutPhotoRows(listOf(1f, 1f, 1f), rowWidth = 3, rowHeight = 1, gap = gap).size)
    }
}
