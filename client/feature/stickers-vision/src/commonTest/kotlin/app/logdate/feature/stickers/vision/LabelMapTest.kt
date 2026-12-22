package app.logdate.feature.stickers.vision

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LabelMapTest {
    private val map = LabelMap(4, 2, byteArrayOf(0, 0, 1, 1, 0, 2, 2, 1))

    @Test
    fun `reads the label under a normalized point`() {
        assertEquals(2, map.labelAt(0.6f, 0.9f))
        assertEquals(1, map.labelAt(0.9f, 0.1f))
        assertEquals(0, map.labelAt(0f, 0f))
    }

    @Test
    fun `clamps points outside the map`() {
        assertEquals(1, map.labelAt(1f, 1f))
        assertEquals(0, map.labelAt(-1f, Float.NaN))
    }

    @Test
    fun `rejects a buffer of the wrong size`() {
        assertFailsWith<IllegalArgumentException> { LabelMap(2, 2, ByteArray(3)) }
    }
}
