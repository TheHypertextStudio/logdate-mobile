package app.logdate.client.stickerkit.render

import app.logdate.client.stickerkit.EmptyStickerOutline
import app.logdate.client.stickerkit.StickerOutline
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

class ComputedOutlineTest {
    private val outline = StickerOutline(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f))

    @Test
    fun `an outline at the current width is drawn`() {
        assertSame(outline, ComputedOutline("art", bucket = 4, outline).outlineToDraw("art", atBucket = 4))
    }

    @Test
    fun `an outline from a narrower width is drawn while the wider one computes`() {
        assertSame(outline, ComputedOutline("art", bucket = 4, outline).outlineToDraw("art", atBucket = 9))
    }

    @Test
    fun `an outline from a wider width is not drawn because it overruns the reserved margin`() {
        assertSame(EmptyStickerOutline, ComputedOutline("art", bucket = 9, outline).outlineToDraw("art", atBucket = 4))
    }

    @Test
    fun `an outline of other artwork is never drawn`() {
        assertNull(ComputedOutline("other", bucket = 4, outline).outlineToDraw("art", atBucket = 4))
    }

    @Test
    fun `nothing is drawn before the first outline arrives`() {
        assertNull(null.outlineToDraw("art", atBucket = 4))
    }

    @Test
    fun `an outline that failed to compute shows the placeholder`() {
        assertNull(ComputedOutline("art", bucket = 4, outline = null).outlineToDraw("art", atBucket = 4))
        assertNull(ComputedOutline("art", bucket = 4, outline = null).outlineToDraw("art", atBucket = 9))
    }
}
