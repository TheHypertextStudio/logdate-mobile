package app.logdate.client.stickerkit.contour

import kotlin.test.Test
import kotlin.test.assertEquals

class OutlineRadiiTest {
    @Test
    fun `the default width on a full grid`() {
        val radii = OutlineRadii.of(0.04f, longEdgeCells = 256)

        assertEquals(10_240L, radii.radiusMilli)
        assertEquals(3, radii.closing)
        assertEquals(5, radii.bridge)
        assertEquals(13_240L, radii.dilationMilli)
        assertEquals(16, radii.padding)
    }

    @Test
    fun `zero and negative widths still close and bridge by one cell`() {
        for (width in listOf(0f, -1f, Float.NaN)) {
            val radii = OutlineRadii.of(width, longEdgeCells = 100)

            assertEquals(0L, radii.radiusMilli)
            assertEquals(1, radii.closing)
            assertEquals(1, radii.bridge)
            assertEquals(3, radii.padding)
        }
    }

    @Test
    fun `widths beyond a quarter of the long edge are clamped`() {
        assertEquals(64_000L, OutlineRadii.of(2f, longEdgeCells = 256).radiusMilli)
    }

    @Test
    fun `the cut limit is half the outline width and at least one cell`() {
        assertEquals(5, OutlineRadii.of(0.04f, longEdgeCells = 256).cutLimit)
        assertEquals(1, OutlineRadii.of(0f, longEdgeCells = 100).cutLimit)
        assertEquals(1, OutlineRadii.of(0.01f, longEdgeCells = 150).cutLimit)
        assertEquals(1, OutlineRadii.of(0.02f, longEdgeCells = 150).cutLimit)
        assertEquals(32, OutlineRadii.of(2f, longEdgeCells = 256).cutLimit)
    }
}
