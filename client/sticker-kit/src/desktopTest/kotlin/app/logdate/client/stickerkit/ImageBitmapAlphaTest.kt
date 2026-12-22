package app.logdate.client.stickerkit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ImageBitmapAlphaTest {
    @Test
    fun `the alpha channel becomes the mask`() {
        startGraphics()
        val bitmap = ImageBitmap(4, 3)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(4f, 3f)) {
            drawRect(Color.Red, topLeft = Offset(1f, 1f), size = Size(2f, 1f))
            drawRect(Color.Blue.copy(alpha = 0.5f), topLeft = Offset(0f, 2f), size = Size(1f, 1f))
        }

        val mask = bitmap.toAlphaMask()

        assertEquals(4, mask.width)
        assertEquals(3, mask.height)
        assertEquals(0, mask[0, 0])
        assertEquals(255, mask[1, 1])
        assertEquals(255, mask[2, 1])
        assertEquals(0, mask[3, 1])
        assertTrue(mask[0, 2] in 126..129, "half alpha was ${mask[0, 2]}")
        assertEquals(MaskBounds(0, 1, 3, 3), mask.bounds(threshold = 100))
    }
}
