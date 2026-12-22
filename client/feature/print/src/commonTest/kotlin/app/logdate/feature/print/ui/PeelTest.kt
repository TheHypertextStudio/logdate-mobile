package app.logdate.feature.print.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PeelTest {
    private val size = Size(200f, 100f)

    @Test
    fun theLooseEndKeepsUpWithTheFinger() {
        val drag = Offset(120f, 0f)

        val end = Peel(size, drag).turnedOver().map(Offset(0f, 50f))

        assertEquals(drag.x, end.x, 0.01f)
        assertEquals(50f, end.y, 0.01f)
    }

    @Test
    fun itFoldsBackTheSameWayInEveryDirection() {
        val drag = Offset(-60f, 80f)
        val corner = Offset(size.width, 0f)

        val end = Peel(size, drag).turnedOver().map(corner)

        assertEquals(corner.x + drag.x, end.x, 0.01f)
        assertEquals(corner.y + drag.y, end.y, 0.01f)
    }

    @Test
    fun nothingIsLooseBeforeItMoves() {
        val still = Peel(size, Offset.Zero)

        assertEquals(0f, still.share)
        assertFalse(still.isOff)
    }

    @Test
    fun itComesOffOnceMostOfItIsLoose() {
        assertFalse(Peel(size, Offset(300f, 0f)).isOff)
        assertTrue(Peel(size, Offset(330f, 0f)).isOff)
        assertEquals(1f, Peel(size, Offset(900f, 0f)).share)
    }
}
