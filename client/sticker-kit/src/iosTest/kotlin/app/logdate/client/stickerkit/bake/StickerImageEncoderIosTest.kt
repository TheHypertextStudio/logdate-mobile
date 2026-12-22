package app.logdate.client.stickerkit.bake

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.client.stickerkit.BakeFormat
import app.logdate.client.stickerkit.startGraphics
import org.jetbrains.skia.Image
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class StickerImageEncoderIosTest {
    private val encoder = platformStickerImageEncoder()

    @Test
    fun `PNG output keeps alpha and opaque color exactly`() {
        val source = sample()

        val bytes = assertNotNull(encoder.encode(source, BakeFormat.PNG))
        val decoded = Image.makeFromEncoded(bytes).toComposeImageBitmap()

        val a = IntArray(16 * 16).also { source.readPixels(it) }
        val b = IntArray(16 * 16).also { decoded.readPixels(it) }
        for (i in a.indices) {
            assertEquals(a[i] ushr 24, b[i] ushr 24, "alpha at pixel $i")
            if (a[i] ushr 24 == 0xFF) assertEquals(a[i], b[i], "color at pixel $i")
        }
    }

    @Test
    fun `WebP output is a WebP file`() {
        val bytes = assertNotNull(encoder.encode(sample(), BakeFormat.WEBP))

        assertEquals("RIFF", bytes.decodeToString(0, 4))
        assertEquals("WEBP", bytes.decodeToString(8, 12))
    }

    @Test
    fun `PNG keeps partial alpha without premultiplying twice`() =
        StickerEncoderChecks.pngKeepsPartialAlpha(encoder) { Image.makeFromEncoded(it).toComposeImageBitmap() }

    private fun sample(): ImageBitmap {
        startGraphics()
        val image = ImageBitmap(16, 16)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(16f, 16f)) {
            drawRect(Color.Red, size = Size(16f, 8f))
            drawRect(Color.Blue.copy(alpha = 0.5f), topLeft = Offset(0f, 8f), size = Size(16f, 8f))
        }
        return image
    }
}
