package app.logdate.feature.print.card

import app.logdate.feature.print.product.PrintArea
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhotoPlacementTest {
    private val frame = PrintArea(0f, 0f, 6f, 4f)
    private val wide = 3f
    private val tall = 0.5f

    @Test
    fun aPictureAlwaysCoversItsFrame() {
        for (aspectRatio in listOf(wide, tall, 1.5f)) {
            for (zoom in listOf(1f, 1.7f, PhotoPlacement.MAX_ZOOM)) {
                for (position in listOf(-1f, 0f, 1f)) {
                    val area = PhotoPlacement(zoom, position, position).pictureArea(frame, aspectRatio)

                    assertTrue(area.left <= TOLERANCE && area.top <= TOLERANCE, "$aspectRatio $zoom $position")
                    assertTrue(area.right >= frame.right - TOLERANCE && area.bottom >= frame.bottom - TOLERANCE)
                }
            }
        }
    }

    @Test
    fun draggingMovesThePictureWithTheFinger() {
        val before = PhotoPlacement().pictureArea(frame, wide)

        val after = PhotoPlacement().moved(1f, 0f, 1f, frame, wide).pictureArea(frame, wide)

        assertEquals(before.left + 1f, after.left, TOLERANCE)
        assertEquals(before.top, after.top, TOLERANCE)
    }

    @Test
    fun draggingStopsAtTheEndOfThePicture() {
        val moved = PhotoPlacement().moved(50f, 50f, 1f, frame, wide)

        assertEquals(0f, moved.pictureArea(frame, wide).left, TOLERANCE)
        assertEquals(0f, moved.y)
    }

    @Test
    fun zoomingKeepsTheMiddleInTheMiddle() {
        val start = PhotoPlacement(x = 0.4f)
        val before = start.pictureArea(frame, wide)

        val after = start.moved(0f, 0f, 1.5f, frame, wide).pictureArea(frame, wide)

        assertEquals((3f - before.left) / before.width, (3f - after.left) / after.width, TOLERANCE)
    }

    @Test
    fun zoomHasLimits() {
        assertEquals(PhotoPlacement.MAX_ZOOM, PhotoPlacement().moved(0f, 0f, 9f, frame, wide).zoom)
        assertEquals(1f, PhotoPlacement().moved(0f, 0f, 0.2f, frame, wide).zoom)
    }

    @Test
    fun smallPicturesAreTooSoftToPrintLarge() {
        val dots = printedDotsPerInch(PhotoPlacement(), frame, photoWidthPx = 600f, photoHeightPx = 400f)

        assertEquals(100f, dots, TOLERANCE)
        assertTrue(dots < BLURRY_DOTS_PER_INCH)
    }

    private companion object {
        const val TOLERANCE = 0.001f
    }
}
