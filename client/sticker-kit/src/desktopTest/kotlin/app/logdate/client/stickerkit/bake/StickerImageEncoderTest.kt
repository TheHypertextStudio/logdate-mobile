package app.logdate.client.stickerkit.bake

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import app.logdate.client.stickerkit.BakeFormat
import app.logdate.client.stickerkit.TestArtwork
import app.logdate.client.stickerkit.isCloseTo
import org.jetbrains.skia.Image
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StickerImageEncoderTest {
    private val encoder = platformStickerImageEncoder()

    @Test
    fun `PNG output decodes to the same pixels`() {
        val source = sample()

        val bytes = assertNotNull(encoder.encode(source, BakeFormat.PNG))

        assertContentEquals(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()), bytes.copyOfRange(0, 4))
        assertSamePixels(source, decode(bytes))
    }

    @Test
    fun `WebP output is a decodable WebP file`() {
        val source = sample()

        val bytes = assertNotNull(encoder.encode(source, BakeFormat.WEBP))
        val decoded = decode(bytes)

        assertEquals("RIFF", bytes.decodeToString(0, 4))
        assertEquals("WEBP", bytes.decodeToString(8, 12))
        assertEquals(source.width, decoded.width)
        assertTrue(decoded.toPixelMap()[16, 8].isCloseTo(source.toPixelMap()[16, 8], 0.06f))
        assertEquals(0f, decoded.toPixelMap()[0, 63].alpha, 0.02f)
    }

    @Test
    fun `PNG keeps partial alpha without premultiplying twice`() = StickerEncoderChecks.pngKeepsPartialAlpha(encoder, ::decode)

    private fun sample(): ImageBitmap =
        TestArtwork.draw(64, 64) {
            drawRect(Brush.horizontalGradient(listOf(Color.Red, Color.Blue)), size = Size(64f, 32f))
            drawRect(
                Brush.horizontalGradient(listOf(Color.Green.copy(alpha = 0f), Color.Green)),
                topLeft = Offset(0f, 32f),
                size = Size(64f, 32f),
            )
        }

    private fun decode(bytes: ByteArray): ImageBitmap = Image.makeFromEncoded(bytes).toComposeImageBitmap()

    /** Alpha matches everywhere and color matches wherever the pixel is opaque. */
    private fun assertSamePixels(
        expected: ImageBitmap,
        actual: ImageBitmap,
    ) {
        assertEquals(expected.width, actual.width)
        assertEquals(expected.height, actual.height)
        val a = IntArray(expected.width * expected.height).also { expected.readPixels(it) }
        val b = IntArray(actual.width * actual.height).also { actual.readPixels(it) }
        for (i in a.indices) {
            assertEquals(a[i] ushr 24, b[i] ushr 24, "alpha at pixel $i")
            if (a[i] ushr 24 == 0xFF) assertEquals(a[i], b[i], "color at pixel $i")
        }
    }
}
