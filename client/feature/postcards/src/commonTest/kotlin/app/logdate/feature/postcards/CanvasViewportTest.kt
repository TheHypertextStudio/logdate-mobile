package app.logdate.feature.postcards

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.ui.CanvasViewportState
import app.logdate.feature.postcards.ui.ViewportSubject
import app.logdate.feature.postcards.ui.fitPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CanvasViewportTest {
    private val phone = Size(400f, 600f)

    private fun carousel(slide: Int) = ViewportSubject(CanvasArea(0f, 0f, 360f * 5, 450f), slideWidth = 360f, slide = slide)

    @Test
    fun `the first slide sits at the margin and the next one shows`() {
        val fit = fitPosition(carousel(slide = 0), phone, slidesInView = 1, margin = 16f)

        val right = fit.offset.x + 360f * fit.scale
        assertEquals(16f, fit.offset.x, 0.01f)
        assertTrue(right < phone.width - 16f, "the next slide should show, but this one ends at $right")
    }

    @Test
    fun `a slide in the middle is centered`() {
        val fit = fitPosition(carousel(slide = 2), phone, slidesInView = 1, margin = 16f)

        assertEquals(phone.width / 2, fit.offset.x + 360f * 2.5f * fit.scale, 0.01f)
    }

    @Test
    fun `the last slide ends at the margin`() {
        val fit = fitPosition(carousel(slide = 4), phone, slidesInView = 1, margin = 16f)

        assertEquals(phone.width - 16f, fit.offset.x + 360f * 5 * fit.scale, 0.01f)
    }

    @Test
    fun `a single image is centered and fits both ways`() {
        val subject = ViewportSubject(CanvasArea(-100f, -50f, 100f, 550f), slideWidth = 200f, slide = 0)
        val fit = fitPosition(subject, phone, slidesInView = 1, margin = 16f)

        assertEquals(phone.width / 2, fit.offset.x, 0.01f)
        assertEquals((600f - 32f) / 600f, fit.scale, 0.001f)
    }

    @Test
    fun `screen and canvas positions convert both ways after zooming`() {
        val viewport = CanvasViewportState()
        viewport.zoomBy(2f, around = Offset(100f, 100f), pan = Offset(10f, 0f), limits = 0.5f..4f)

        val onCanvas = viewport.toCanvas(Offset(110f, 100f))
        assertEquals(Offset(100f, 100f), onCanvas)
        assertEquals(Offset(110f, 100f), viewport.toScreen(onCanvas))
        assertTrue(viewport.isZoomed)
    }
}
