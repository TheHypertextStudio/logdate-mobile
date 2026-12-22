package app.logdate.client.stickerkit

import app.logdate.client.stickerkit.ContourFixtures.inDisk
import app.logdate.client.stickerkit.contour.WorkingGrid
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StickerContourTest {
    @Test
    fun `an empty mask has an empty outline`() {
        assertEquals(0, StickerContour.compute(AlphaMask.empty(32, 32), 0.04f).points.size)
        assertEquals(0, StickerContour.compute(AlphaMask(0, 0, ByteArray(0)), 0.04f).points.size)
    }

    @Test
    fun `a square without an outline is traced at its edges`() {
        val mask = ContourFixtures.mask(40, 40) { x, y -> x in 10..29 && y in 10..29 }

        val outline = StickerContour.compute(mask, 0f)
        val box = OutlineMeasure.bounds(outline, 40, 40)

        assertEquals(10f, box.left, 1f)
        assertEquals(30f, box.right, 1f)
        assertEquals(10f, box.top, 1f)
        assertEquals(30f, box.bottom, 1f)
        assertTrue(OutlineMeasure.contains(outline, 40, 40, 20f, 20f))
        assertFalse(OutlineMeasure.contains(outline, 40, 40, 5f, 5f))
        assertEquals(400f, OutlineMeasure.area(outline, 40, 40), 60f)
        assertCovered(mask, outline)
    }

    @Test
    fun `a large square without an outline keeps its corners`() {
        val mask = ContourFixtures.mask(200, 200) { _, _ -> true }

        assertCovered(mask, StickerContour.compute(mask, 0f))
    }

    @Test
    fun `a full size square without an outline keeps its corners`() {
        val mask = ContourFixtures.mask(1024, 1024) { _, _ -> true }

        assertCovered(mask, StickerContour.compute(mask, 0f))
    }

    @Test
    fun `a large disk keeps a smooth outline`() {
        val mask = ContourFixtures.mask(1024, 1024) { x, y -> inDisk(x, y, 512, 512, 450) }

        val outline = StickerContour.compute(mask, 0.04f)
        val run = OutlineMeasure.longestStraightRun(outline, 1024, 1024)
        val vertices = outline.points.size / 2

        assertTrue(run < 32f, "longest straight run of $run pixels reads as a polygon")
        assertTrue(vertices in 200..300, "$vertices vertices")
    }

    @Test
    fun `a star without an outline keeps its tips`() {
        val mask = ContourFixtures.star()

        assertCovered(mask, StickerContour.compute(mask, 0f))
    }

    @Test
    fun `a star without an outline gets points beside its tips`() {
        val mask = ContourFixtures.star()
        val traced = checkNotNull(StickerContour.traceSilhouette(mask, 0f))

        val outline = StickerContour.compute(mask, 0f)

        assertTrue(outline.points.size > traced.loop.size * 4, "the 36 degree tips are split")
    }

    @Test
    fun `a star at the default width is smoothed without extra points`() {
        assertSmoothedWithoutExtraPoints(ContourFixtures.star(), 0.04f)
    }

    @Test
    fun `cat ears at the default width are smoothed without extra points`() {
        assertSmoothedWithoutExtraPoints(ContourFixtures.cat(), 0.04f)
    }

    @Test
    fun `a wide rectangle with a hairline outline keeps its corners`() {
        val mask = ContourFixtures.mask(300, 120) { _, _ -> true }

        for (width in listOf(0f, 0.005f, 0.01f)) {
            assertCovered(mask, StickerContour.compute(mask, width))
        }
    }

    @Test
    fun `the outline grows by the outline width`() {
        val mask = ContourFixtures.mask(100, 100) { x, y -> x in 30..69 && y in 30..69 }

        val box = OutlineMeasure.bounds(StickerContour.compute(mask, 0.1f), 100, 100)

        assertEquals(20f, box.left, 1.5f)
        assertEquals(80f, box.right, 1.5f)
        assertEquals(20f, box.top, 1.5f)
        assertEquals(80f, box.bottom, 1.5f)
    }

    @Test
    fun `the outline extends past the artwork edges`() {
        val mask = ContourFixtures.mask(50, 50) { _, _ -> true }

        val outline = StickerContour.compute(mask, 0.1f)
        val box = OutlineMeasure.bounds(outline, 50, 50)

        assertEquals(-5f, box.left, 1.5f)
        assertEquals(55f, box.right, 1.5f)
        assertTrue(outline.points.any { it < 0f })
        assertTrue(outline.points.any { it > 1f })
    }

    @Test
    fun `two separated disks get one outline with a bridge`() {
        val mask = ContourFixtures.mask(100, 50) { x, y -> inDisk(x, y, 25, 25, 12) || inDisk(x, y, 75, 25, 12) }

        val outline = StickerContour.compute(mask, 0.04f)

        assertTrue(OutlineMeasure.contains(outline, 100, 50, 25f, 25f))
        assertTrue(OutlineMeasure.contains(outline, 100, 50, 75f, 25f))
        assertTrue(OutlineMeasure.contains(outline, 100, 50, 50f, 25f), "bridge between the disks")
        assertFalse(OutlineMeasure.contains(outline, 100, 50, 50f, 8f))
        assertFalse(OutlineMeasure.contains(outline, 100, 50, 50f, 42f))
    }

    @Test
    fun `a ring is outlined as one solid piece`() {
        val mask = ContourFixtures.mask(60, 60) { x, y -> inDisk(x, y, 30, 30, 20) && !inDisk(x, y, 30, 30, 10) }

        val outline = StickerContour.compute(mask, 0.02f)

        assertTrue(OutlineMeasure.contains(outline, 60, 60, 30f, 30f))
        assertTrue(OutlineMeasure.area(outline, 60, 60) > 0.95f * 3.14159f * 20f * 20f)
    }

    @Test
    fun `a speck far from the sticker gets no bridge`() {
        val mask = ContourFixtures.mask(100, 100) { x, y -> inDisk(x, y, 40, 50, 30) || (x == 95 && y == 5) }

        val outline = StickerContour.compute(mask, 0.02f)

        assertFalse(OutlineMeasure.contains(outline, 100, 100, 95f, 5f))
        assertTrue(OutlineMeasure.bounds(outline, 100, 100).right < 76f)
    }

    @Test
    fun `forty separated pieces get one outline around all of them`() {
        assertOneOutlineAroundFortyDisks(width = 340, height = 220, spacing = 40, outlineWidth = 0.01f)
    }

    @Test
    fun `forty separated pieces at the default width stay within the outline width`() {
        assertOneOutlineAroundFortyDisks(width = 1000, height = 640, spacing = 120, outlineWidth = 0.04f)
    }

    @Test
    fun `identical masks give identical outlines`() {
        val first = StickerContour.compute(ContourFixtures.golden(), 0.04f)
        val second = StickerContour.compute(ContourFixtures.golden(), 0.04f)

        assertTrue(first.points.isNotEmpty())
        assertContentEquals(first.points.map { it.toRawBits() }, second.points.map { it.toRawBits() })
    }

    /**
     * A lattice of 8 by 5 disks, [spacing] pixels apart, far enough apart to stay separate after
     * the outline grows. The outline holds every disk and reaches past the working cells the
     * disks cover by at most the outline width plus one working cell.
     */
    private fun assertOneOutlineAroundFortyDisks(
        width: Int,
        height: Int,
        spacing: Int,
        outlineWidth: Float,
    ) {
        val margin = spacing * 3 / 4
        val radius = 6
        val columns = 8
        val rows = 5
        val mask = ContourFixtures.diskLattice(width, height, spacing, margin, columns, rows, radius)

        val outline = StickerContour.compute(mask, outlineWidth)
        val box = OutlineMeasure.bounds(outline, width, height)

        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val cx = margin + column * spacing
                val cy = margin + row * spacing
                assertTrue(OutlineMeasure.contains(outline, width, height, cx.toFloat(), cy.toFloat()), "piece at $cx $cy")
            }
        }
        val cell = WorkingGrid.factorFor(width, height)
        val reach = outlineWidth * maxOf(width, height) + cell
        val left = (margin - radius) / cell * cell
        val top = (margin - radius) / cell * cell
        val right = (margin + (columns - 1) * spacing + radius + cell) / cell * cell
        val bottom = (margin + (rows - 1) * spacing + radius + cell) / cell * cell
        assertTrue(box.left <= margin - radius, "left bound covers the pieces")
        assertTrue(box.right >= margin + (columns - 1) * spacing + radius, "right bound covers the pieces")
        assertTrue(box.top <= margin - radius, "top bound covers the pieces")
        assertTrue(box.bottom >= margin + (rows - 1) * spacing + radius, "bottom bound covers the pieces")
        assertTrue(box.left >= left - reach, "left bound ${box.left} reaches more than $reach pixels past $left")
        assertTrue(box.right <= right + reach, "right bound ${box.right} reaches more than $reach pixels past $right")
        assertTrue(box.top >= top - reach, "top bound ${box.top} reaches more than $reach pixels past $top")
        assertTrue(box.bottom <= bottom + reach, "bottom bound ${box.bottom} reaches more than $reach pixels past $bottom")
    }

    private fun assertSmoothedWithoutExtraPoints(
        mask: AlphaMask,
        width: Float,
    ) {
        val traced = checkNotNull(StickerContour.traceSilhouette(mask, width))

        val outline = StickerContour.compute(mask, width)

        assertEquals(traced.loop.size * 4, outline.points.size, "two Chaikin passes quadruple the simplified loop when nothing is split")
    }

    private fun assertCovered(
        mask: AlphaMask,
        outline: StickerOutline,
    ) {
        val cell = WorkingGrid.factorFor(mask.width, mask.height).toFloat()
        val outside = OutlineMeasure.uncovered(outline, mask, cell)

        assertEquals(0, outside, "opaque pixel centres more than a working cell outside the outline")
    }
}
