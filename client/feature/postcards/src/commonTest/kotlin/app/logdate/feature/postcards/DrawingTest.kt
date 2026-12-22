package app.logdate.feature.postcards

import app.logdate.feature.postcards.model.InkPoint
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.ShapeKind
import app.logdate.feature.postcards.model.drawnShape
import app.logdate.feature.postcards.model.inkStroke
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DrawingTest {
    @Test
    fun `a stroke keeps its points where they were drawn`() {
        val drawn = listOf(InkPoint(30f, 80f, 1f), InkPoint(10f, 60f, 0.5f), InkPoint(50f, 70f, 1f))

        val stroke = assertNotNull(inkStroke(drawn, InkTool.PEN, "#2E2B28"))

        assertEquals(drawn, stroke.points.map { it.copy(x = it.x + stroke.transform.x, y = it.y + stroke.transform.y) })
        assertEquals(0f, stroke.points.minOf { it.x })
    }

    @Test
    fun `a tap draws nothing`() {
        assertNull(inkStroke(listOf(InkPoint(1f, 1f, 1f)), InkTool.PEN, "#2E2B28"))
        assertNull(drawnShape(ShapeKind.ARROW, 10f, 10f, 12f, 11f, "#2E2B28"))
    }

    @Test
    fun `a rectangle covers the drag whichever corner it began at`() {
        val shape = assertNotNull(drawnShape(ShapeKind.RECTANGLE, 100f, 90f, 20f, 40f, "#2E2B28"))

        assertEquals(80f, shape.width)
        assertEquals(50f, shape.height)
        assertEquals(20f, shape.transform.x)
        assertEquals(40f, shape.transform.y)
    }

    @Test
    fun `an arrow follows the drag in any direction`() {
        val up = assertNotNull(drawnShape(ShapeKind.ARROW, 50f, 100f, 50f, 0f, "#2E2B28"))

        assertEquals(100f, up.width)
        assertEquals(-90f, up.transform.rotation, 0.01f)
        assertEquals(50f, up.transform.x + up.width / 2)
        assertEquals(50f, up.transform.y + up.height / 2)
    }
}
