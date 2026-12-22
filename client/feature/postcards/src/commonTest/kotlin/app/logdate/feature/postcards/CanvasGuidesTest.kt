package app.logdate.feature.postcards

import androidx.compose.ui.geometry.Offset
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.model.ElementTransform
import app.logdate.feature.postcards.model.GUIDE_MARGIN
import app.logdate.feature.postcards.model.SnapTargets
import app.logdate.feature.postcards.model.linesOn
import app.logdate.feature.postcards.model.straightened
import app.logdate.feature.postcards.ui.SnapLines
import app.logdate.feature.postcards.ui.SnappingDrag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CanvasGuidesTest {
    private val slides = listOf(CanvasArea(0f, 0f, 300f, 400f), CanvasArea(300f, 0f, 600f, 400f))
    private val reach = 6f
    private val item = CanvasArea(0f, 0f, 100f, 60f)

    private fun itemAt(
        x: Float,
        y: Float,
    ) = CanvasArea(x, y, x + 100f, y + 60f)

    @Test
    fun `an item near the middle of a slide moves onto it and shows the line`() {
        val snap = targets().snap(itemAt(97f, 20f), reach)

        assertEquals(3f, snap.dx)
        assertEquals(0f, snap.dy)
        assertEquals(listOf(150f), snap.lines.map { it.position })
    }

    @Test
    fun `an item further away than the reach stays where it is`() {
        val snap = targets().snap(itemAt(90f, 20f), reach)

        assertEquals(0f, snap.dx)
        assertTrue(snap.lines.isEmpty())
    }

    @Test
    fun `items line up with the edges of others on the same slide only`() {
        val beside = CanvasArea(40f, 200f, 90f, 260f)
        val onNextSlide = CanvasArea(420f, 200f, 470f, 303f)
        val targets = targets(others = listOf(beside, onNextSlide))

        assertEquals(-2f, targets.snap(itemAt(42f, 20f), reach).dx)
        assertEquals(0f, targets.snap(itemAt(33f, 305f), reach).dy)
    }

    @Test
    fun `grid and margin lines pull only while they are shown`() {
        val item = itemAt(GUIDE_MARGIN + 2f, 20f + 50f)

        assertEquals(0f, targets().snap(item, reach).dx)
        assertEquals(-2f, targets(guides = setOf(CanvasGuide.MARGINS)).snap(item, reach).dx)
        assertEquals(4f, targets(guides = setOf(CanvasGuide.GRID)).snap(itemAt(96f - 0f, 90f), reach).dx)
    }

    @Test
    fun `a free postcard still lines items up with each other`() {
        val targets = SnapTargets(slides = emptyList(), others = listOf(CanvasArea(200f, 0f, 260f, 60f)), shown = emptyList())

        val snap = targets.snap(itemAt(5f, 3f), reach)

        assertEquals(0f, snap.dx)
        assertEquals(-3f, snap.dy)
    }

    @Test
    fun `guides draw nothing until they are turned on`() {
        assertTrue(CanvasGuide.default.linesOn(slides).isEmpty())
        assertEquals(8, setOf(CanvasGuide.GRID).linesOn(slides).size)
        assertEquals(8, setOf(CanvasGuide.MARGINS).linesOn(slides).size)
    }

    @Test
    fun `a slow drag passes over a line with one tick and loses no distance`() {
        var ticks = 0
        val lines = SnapLines()
        val drag = SnappingDrag(ElementTransform(x = 80f, y = 20f)) { ticks++ }
        val targets = targets()
        var x = 80f
        val stops =
            List(40) {
                x += drag.move(Offset(1f, 0f), item, targets, reach, lines).x
                x
            }

        assertEquals(1, ticks)
        assertEquals(13, stops.count { it == 100f })
        assertEquals(120f, stops.last())
        assertFalse(lines.isShown)
    }

    @Test
    fun `an item that starts on a line does not tick until it reaches another`() {
        var ticks = 0
        val drag = SnappingDrag(ElementTransform(x = 100f, y = 20f)) { ticks++ }

        drag.move(Offset(1f, 0f), item, targets(), reach, SnapLines())

        assertEquals(0, ticks)
    }

    @Test
    fun `turning rests at a straight angle and ticks once`() {
        assertEquals(90f, straightened(88f))
        assertEquals(84f, straightened(84f))
        assertEquals(180f, straightened(178f))
        var ticks = 0
        val drag = SnappingDrag(ElementTransform(rotation = 10f)) { ticks++ }
        var angle = 10f
        repeat(20) { angle += drag.turn(-1f, isSnapping = true) }

        assertEquals(1, ticks)
        assertEquals(-10f, angle)
    }

    private fun targets(
        others: List<CanvasArea> = emptyList(),
        guides: Set<CanvasGuide> = emptySet(),
    ) = SnapTargets(slides, others, guides.linesOn(slides))
}
