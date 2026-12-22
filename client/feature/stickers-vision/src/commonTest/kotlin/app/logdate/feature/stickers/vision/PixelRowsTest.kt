package app.logdate.feature.stickers.vision

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class PixelRowsTest {
    @Test
    fun `drops row padding from one byte pixels`() {
        val rows = byteArrayOf(1, 2, 9, 9, 3, 4, 9, 9)

        assertContentEquals(byteArrayOf(1, 2, 3, 4), PixelRows.packBytes(rows, bytesPerRow = 4, width = 2, height = 2))
    }

    @Test
    fun `converts float coverage to alpha and drops padding`() {
        val rows = floatRow(listOf(0f, 2f), bytesPerRow = 12) + floatRow(listOf(-1f, 0.25f), bytesPerRow = 12)

        val alpha = PixelRows.floatsToAlpha(rows, bytesPerRow = 12, width = 2, height = 2)

        assertContentEquals(byteArrayOf(0, 255.toByte(), 0, 64), alpha)
    }

    @Test
    fun `rounds half coverage up`() {
        assertEquals(128, PixelRows.coverageToAlpha(0.5f))
        assertEquals(255, PixelRows.coverageToAlpha(1f))
        assertEquals(0, PixelRows.coverageToAlpha(Float.NaN))
    }
}

private fun floatRow(
    values: List<Float>,
    bytesPerRow: Int,
): ByteArray {
    val row = ByteArray(bytesPerRow)
    values.forEachIndexed { index, value ->
        val bits = value.toRawBits()
        for (byte in 0 until 4) row[index * 4 + byte] = (bits shr (8 * byte)).toByte()
    }
    return row
}
