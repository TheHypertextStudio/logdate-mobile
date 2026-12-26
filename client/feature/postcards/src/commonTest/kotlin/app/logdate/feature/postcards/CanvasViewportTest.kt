package app.logdate.feature.postcards

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.ui.CanvasPadding
import app.logdate.feature.postcards.ui.CanvasViewportState
import app.logdate.feature.postcards.ui.SlideArrangement
import app.logdate.feature.postcards.ui.ViewportSubject
import app.logdate.feature.postcards.ui.fitPosition
import app.logdate.feature.postcards.ui.heightAcross
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CanvasViewportTest {
    private val phone = Size(400f, 600f)

    private fun carousel(slide: Int) = ViewportSubject(CanvasArea(0f, 0f, 360f * 5, 450f), slideWidth = 360f, slide = slide)

    @Test
    fun `the first slide sits at the margin and the next one shows`() {
        val fit = fitPosition(carousel(slide = 0), phone, SlideArrangement(16f))

        val right = fit.offset.x + 360f * fit.scale
        assertEquals(16f, fit.offset.x, 0.01f)
        assertTrue(right < phone.width - 16f, "the next slide should show, but this one ends at $right")
    }

    @Test
    fun `a slide in the middle is centered`() {
        val fit = fitPosition(carousel(slide = 2), phone, SlideArrangement(16f))

        assertEquals(phone.width / 2, fit.offset.x + 360f * 2.5f * fit.scale, 0.01f)
    }

    @Test
    fun `the last slide ends at the margin`() {
        val fit = fitPosition(carousel(slide = 4), phone, SlideArrangement(16f))

        assertEquals(phone.width - 16f, fit.offset.x + 360f * 5 * fit.scale, 0.01f)
    }

    @Test
    fun `a wide window shows more slides at full height instead of smaller ones`() {
        val fit = fitPosition(carousel(slide = 0), Size(1200f, 600f), SlideArrangement(16f))

        assertEquals((600f - 32f) / 450f, fit.scale, 0.001f)
        assertEquals(16f, fit.offset.x, 0.01f)
    }

    @Test
    fun `a canvas as tall as a slide needs has no empty space above it`() {
        val subject = carousel(slide = 0)
        val fit = fitPosition(subject, Size(phone.width, subject.heightAcross(phone.width, SlideArrangement(16f))), SlideArrangement(16f))

        assertEquals(16f, fit.offset.y, 0.01f)
    }

    @Test
    fun `a single image is centered and fits both ways`() {
        val subject = ViewportSubject(CanvasArea(-100f, -50f, 100f, 550f), slideWidth = 200f, slide = 0)
        val fit = fitPosition(subject, phone, SlideArrangement(16f))

        assertEquals(phone.width / 2, fit.offset.x, 0.01f)
        assertEquals((600f - 32f) / 600f, fit.scale, 0.001f)
    }

    @Test
    fun `slides fit between the controls while the ones beside them run on under them`() {
        val padding = CanvasPadding(left = 88f, top = 0f, right = 88f, bottom = 40f)
        val fit = fitPosition(carousel(slide = 2), Size(800f, 360f), SlideArrangement(16f), padding)

        assertEquals((360f - 40f - 32f) / 450f, fit.scale, 0.001f)
        assertEquals(400f, fit.offset.x + 360f * 2.5f * fit.scale, 0.01f)
        assertEquals(16f, fit.offset.y, 0.01f)
        assertTrue(fit.offset.x < 88f, "slides should reach under the controls at the side")
    }

    @Test
    fun `the first slide starts beside the controls instead of under them`() {
        val fit = fitPosition(carousel(slide = 0), Size(800f, 360f), SlideArrangement(16f), CanvasPadding(left = 88f, right = 88f))

        assertEquals(88f + 16f, fit.offset.x, 0.01f)
    }

    @Test
    fun `an item across two slides is centered while it is worked on`() {
        val fit = fitPosition(carousel(slide = 1).copy(focus = 720f), phone, SlideArrangement(16f))

        assertEquals(phone.width / 2, fit.offset.x + 720f * fit.scale, 0.01f)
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
