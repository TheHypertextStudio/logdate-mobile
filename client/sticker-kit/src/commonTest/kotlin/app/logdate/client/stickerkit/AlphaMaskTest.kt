package app.logdate.client.stickerkit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AlphaMaskTest {
    @Test
    fun `reads alpha as an unsigned value`() {
        val mask = AlphaMask(2, 1, byteArrayOf(0, 255.toByte()))

        assertEquals(0, mask[0, 0])
        assertEquals(255, mask[1, 0])
    }

    @Test
    fun `rejects alpha of the wrong length`() {
        assertFailsWith<IllegalArgumentException> { AlphaMask(2, 2, ByteArray(3)) }
    }

    @Test
    fun `an empty mask has no bounds`() {
        val mask = AlphaMask.empty(8, 4)

        assertNull(mask.bounds())
        assertTrue(mask.isEmpty())
    }

    @Test
    fun `bounds end one past the last covered pixel`() {
        val mask = AlphaMask.empty(10, 6)
        mask.alpha[2 * 10 + 3] = 200.toByte()
        mask.alpha[4 * 10 + 7] = 255.toByte()

        val bounds = mask.bounds()

        assertEquals(MaskBounds(left = 3, top = 2, right = 8, bottom = 5), bounds)
        assertEquals(5, bounds!!.right - bounds.left)
        assertFalse(mask.isEmpty())
    }

    @Test
    fun `bounds honour the threshold`() {
        val mask = AlphaMask.empty(4, 4)
        mask.alpha[1 * 4 + 1] = 127
        mask.alpha[2 * 4 + 2] = 128.toByte()

        assertEquals(MaskBounds(2, 2, 3, 3), mask.bounds())
        assertEquals(MaskBounds(1, 1, 3, 3), mask.bounds(threshold = 100))
        assertTrue(mask.isEmpty(threshold = 129))
    }
}
