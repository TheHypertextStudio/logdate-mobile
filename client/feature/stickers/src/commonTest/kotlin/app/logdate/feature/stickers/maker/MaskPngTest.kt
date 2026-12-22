package app.logdate.feature.stickers.maker

import app.logdate.client.stickerkit.AlphaMask
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MaskPngTest {
    @Test
    fun `starts with the PNG signature and an 8 bit grayscale header`() {
        val png = MaskPng.encode(AlphaMask(3, 2, ByteArray(6) { (it * 40).toByte() }))

        assertContentEquals(
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
            png.copyOfRange(0, 8),
        )
        assertEquals("IHDR", png.copyOfRange(12, 16).decodeToString())
        assertEquals(3, png.readInt(16))
        assertEquals(2, png.readInt(20))
        assertEquals(8, png[24].toInt(), "bit depth")
        assertEquals(0, png[25].toInt(), "grayscale colour type")
    }

    @Test
    fun `ends with the standard IEND chunk`() {
        val png = MaskPng.encode(AlphaMask.empty(4, 4))

        assertContentEquals(
            byteArrayOf(0, 0, 0, 0, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte()),
            png.copyOfRange(png.size - 12, png.size),
        )
    }

    @Test
    fun `checksums match their published reference values`() {
        assertEquals(0xAE426082.toInt(), MaskPng.crc32("IEND".encodeToByteArray()))
        assertEquals(0x11E60398, MaskPng.adler32("Wikipedia".encodeToByteArray()))
    }

    @Test
    fun `a selection mask is far smaller than its raw pixels`() {
        val size = 512
        val alpha =
            ByteArray(size * size) { index ->
                val dx = index % size - size / 2
                val dy = index / size - size / 2
                (if (dx * dx + dy * dy < 180 * 180) 255 else 0).toByte()
            }

        val png = MaskPng.encode(AlphaMask(size, size, alpha))

        assertTrue(png.size < size * size / 10, "encoded to ${png.size} bytes")
    }

    private fun ByteArray.readInt(offset: Int): Int =
        ((this[offset].toInt() and 0xFF) shl 24) or
            ((this[offset + 1].toInt() and 0xFF) shl 16) or
            ((this[offset + 2].toInt() and 0xFF) shl 8) or
            (this[offset + 3].toInt() and 0xFF)
}
