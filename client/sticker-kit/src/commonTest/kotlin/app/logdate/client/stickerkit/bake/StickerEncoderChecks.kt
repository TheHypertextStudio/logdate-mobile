package app.logdate.client.stickerkit.bake

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import app.logdate.client.stickerkit.BakeFormat
import app.logdate.client.stickerkit.TestArtwork
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Encoder checks that must hold on every platform; each platform's test class passes its own decoder. */
internal object StickerEncoderChecks {
    private const val SIDE = 16
    private const val OPAQUE_WHITE_FLOOR = 250

    /**
     * Pixels at partial alpha come back exactly as they went in. Encoding straight color a second
     * time as premultiplied would darken them, so white at half alpha is also checked to stay white.
     */
    fun pngKeepsPartialAlpha(
        encoder: StickerImageEncoder,
        decode: (ByteArray) -> ImageBitmap,
    ) {
        val source =
            TestArtwork.draw(SIDE, SIDE) {
                drawRect(Color.White.copy(alpha = 0.5f), size = Size(SIDE.toFloat(), SIDE / 2f))
                drawRect(TestArtwork.Orange.copy(alpha = 0.25f), topLeft = Offset(0f, SIDE / 2f), size = Size(SIDE.toFloat(), SIDE / 2f))
            }

        val decoded = decode(assertNotNull(encoder.encode(source, BakeFormat.PNG)))

        val expected = IntArray(SIDE * SIDE).also { source.readPixels(it) }
        val actual = IntArray(SIDE * SIDE).also { decoded.readPixels(it) }
        for (i in expected.indices) assertEquals(expected[i], actual[i], "pixel $i")
        val white = actual[0]
        assertTrue(white ushr ALPHA_SHIFT in HALF_ALPHA_RANGE, "alpha of ${white.toString(HEX)}")
        assertTrue(
            listOf(RED_SHIFT, GREEN_SHIFT, 0).all { (white ushr it) and BYTE_MASK >= OPAQUE_WHITE_FLOOR },
            "color of ${white.toString(HEX)}",
        )
    }

    private const val ALPHA_SHIFT = 24
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
    private const val BYTE_MASK = 0xFF
    private const val HEX = 16
    private val HALF_ALPHA_RANGE = 126..130
}
