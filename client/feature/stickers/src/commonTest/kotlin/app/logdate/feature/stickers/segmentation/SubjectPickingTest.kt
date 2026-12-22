package app.logdate.feature.stickers.segmentation

import app.logdate.client.stickerkit.AlphaMask
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SubjectPickingTest {
    @Test
    fun `maps normalized points to pixels and clamps the far edge`() {
        assertEquals(PixelPoint(0, 0), NormalizedPoint(0f, 0f).toPixel(10, 4))
        assertEquals(PixelPoint(9, 3), NormalizedPoint(1f, 1f).toPixel(10, 4))
        assertEquals(PixelPoint(5, 2), NormalizedPoint(0.55f, 0.5f).toPixel(10, 4))
        assertEquals(PixelPoint(0, 0), NormalizedPoint(-0.3f, Float.NaN).toPixel(10, 4))
    }

    @Test
    fun `picks the subject under the point`() {
        val left = candidate(1) { x, _ -> if (x < 2) 255 else 0 }
        val right = candidate(2) { x, _ -> if (x >= 2) 255 else 0 }

        assertEquals(2, listOf(left, right).subjectAt(NormalizedPoint(0.75f, 0.5f))?.id)
        assertEquals(1, listOf(left, right).subjectAt(NormalizedPoint(0.1f, 0.5f))?.id)
    }

    @Test
    fun `needs half coverage to pick`() {
        assertNull(listOf(candidate(1) { _, _ -> 127 }).subjectAt(NormalizedPoint(0.5f, 0.5f)))
        assertEquals(1, listOf(candidate(1) { _, _ -> 128 }).subjectAt(NormalizedPoint(0.5f, 0.5f))?.id)
    }

    @Test
    fun `prefers the strongest mask where subjects overlap`() {
        val faint = candidate(1) { _, _ -> 200 }
        val strong = candidate(2) { _, _ -> 255 }

        assertEquals(2, listOf(faint, strong).subjectAt(NormalizedPoint(0.5f, 0.5f))?.id)
    }
}

private fun candidate(
    id: Int,
    alphaAt: (x: Int, y: Int) -> Int,
): SubjectCandidate {
    val mask = AlphaMask(4, 2, ByteArray(8) { alphaAt(it % 4, it / 4).toByte() })
    return SubjectCandidate(id = id, mask = mask, bounds = requireNotNull(mask.bounds(threshold = 1)), score = 1f)
}
