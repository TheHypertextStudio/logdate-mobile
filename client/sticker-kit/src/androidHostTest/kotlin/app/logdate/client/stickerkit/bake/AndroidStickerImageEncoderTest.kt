package app.logdate.client.stickerkit.bake

import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.client.stickerkit.BakeFormat
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Runs Android's real Bitmap.compress through Robolectric's native graphics, on the host JVM only. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidStickerImageEncoderTest {
    private val encoder = platformStickerImageEncoder()

    private companion object {
        const val RIFF_HEADER_BYTES = 12
        const val FOURCC_BYTES = 4
        const val SIZE_BYTES = 4
        const val CHUNK_HEADER_BYTES = FOURCC_BYTES + SIZE_BYTES
        const val BITS_PER_BYTE = 8
    }

    @Test
    fun `WebP output is lossless`() {
        val source = sample()

        val bytes = assertNotNull(encoder.encode(source, BakeFormat.WEBP))

        val chunks = webpChunks(bytes)
        assertEquals("RIFF", bytes.decodeToString(0, 4))
        assertEquals("WEBP", bytes.decodeToString(8, 12))
        assertTrue("VP8L" in chunks, "no lossless image chunk in $chunks")
        assertTrue("VP8 " !in chunks && "ALPH" !in chunks, "lossy image chunks in $chunks")
        assertSamePixels(source, BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap())
    }

    @Test
    fun `PNG output decodes to the same pixels`() {
        val source = sample()

        val bytes = assertNotNull(encoder.encode(source, BakeFormat.PNG))

        assertSamePixels(source, BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap())
    }

    @Test
    fun `PNG keeps partial alpha without premultiplying twice`() =
        StickerEncoderChecks.pngKeepsPartialAlpha(encoder) { BitmapFactory.decodeByteArray(it, 0, it.size).asImageBitmap() }

    /** The chunk names of a WebP file in order: an optional `VP8X` header, then `VP8L` (lossless) or `VP8 ` (lossy) image data. */
    private fun webpChunks(bytes: ByteArray): List<String> {
        val chunks = mutableListOf<String>()
        var offset = RIFF_HEADER_BYTES
        while (offset + CHUNK_HEADER_BYTES <= bytes.size) {
            chunks += bytes.decodeToString(offset, offset + FOURCC_BYTES)
            val size = (0 until SIZE_BYTES).sumOf { (bytes[offset + FOURCC_BYTES + it].toInt() and 0xFF) shl (BITS_PER_BYTE * it) }
            offset += CHUNK_HEADER_BYTES + size + (size and 1)
        }
        return chunks
    }

    private fun sample(): ImageBitmap {
        val image = ImageBitmap(16, 16)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(16f, 16f)) {
            drawRect(Color.Red, size = Size(16f, 8f))
            drawRect(Color.Blue.copy(alpha = 0.5f), topLeft = Offset(0f, 8f), size = Size(16f, 8f))
        }
        return image
    }

    private fun assertSamePixels(
        expected: ImageBitmap,
        actual: ImageBitmap,
    ) {
        val a = IntArray(16 * 16).also { expected.readPixels(it) }
        val b = IntArray(16 * 16).also { actual.readPixels(it) }
        for (i in a.indices) {
            assertEquals(a[i] ushr 24, b[i] ushr 24, "alpha at pixel $i")
            if (a[i] ushr 24 == 0xFF) assertEquals(a[i], b[i], "color at pixel $i")
        }
    }
}
