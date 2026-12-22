package app.logdate.feature.stickers.segmentation

import app.logdate.client.stickerkit.AlphaMask
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class MaskEditsTest {
    @Test
    fun `union keeps the stronger alpha of each pixel`() {
        val merged = MaskEdits.union(maskOf(2, 1, 255, 0), maskOf(2, 1, 10, 100))

        assertContentEquals(bytesOf(255, 100), merged.alpha)
    }

    @Test
    fun `union rejects masks of different sizes`() {
        assertFailsWith<IllegalArgumentException> {
            MaskEdits.union(AlphaMask.empty(2, 2), AlphaMask.empty(3, 2))
        }
    }

    @Test
    fun `union leaves both inputs unchanged`() {
        val first = maskOf(2, 1, 255, 0)
        val second = maskOf(2, 1, 10, 100)
        val firstBefore = first.alpha.copyOf()
        val secondBefore = second.alpha.copyOf()

        val merged = MaskEdits.union(first, second)

        assertContentEquals(firstBefore, first.alpha)
        assertContentEquals(secondBefore, second.alpha)
        assertNotSame(first.alpha, merged.alpha)
        assertNotSame(second.alpha, merged.alpha)
    }

    @Test
    fun `brush paints a disc sized against the long edge`() {
        val painted = MaskEdits.brush(AlphaMask.empty(10, 10), NormalizedPoint(0.5f, 0.5f), radiusFraction = 0.2f, add = true)

        assertEquals(12, painted.opaqueCount())
        assertEquals(255, painted[4, 4])
        assertEquals(255, painted[3, 4])
        assertEquals(0, painted[3, 3])
        assertEquals(0, painted[2, 5])
    }

    @Test
    fun `brush stays round on a wide mask`() {
        val painted = MaskEdits.brush(AlphaMask.empty(20, 10), NormalizedPoint(0.5f, 0.5f), radiusFraction = 0.1f, add = true)

        assertEquals(12, painted.opaqueCount())
        assertEquals(255, painted[10, 5])
        assertEquals(255, painted[8, 4])
        assertEquals(0, painted[8, 3])
    }

    @Test
    fun `brush stays round on a tall mask`() {
        val painted = MaskEdits.brush(AlphaMask.empty(10, 20), NormalizedPoint(0.5f, 0.5f), radiusFraction = 0.1f, add = true)

        assertEquals(12, painted.opaqueCount())
        assertEquals(255, painted[5, 10])
        assertEquals(255, painted[3, 9])
        assertEquals(255, painted[4, 8])
        assertEquals(0, painted[3, 8])
        assertEquals(0, painted[2, 10])
    }

    @Test
    fun `brush erases when not adding`() {
        val erased = MaskEdits.brush(opaque(10, 10), NormalizedPoint(0.5f, 0.5f), radiusFraction = 0.2f, add = false)

        assertEquals(100 - 12, erased.opaqueCount())
        assertEquals(0, erased[4, 4])
    }

    @Test
    fun `brush leaves its input unchanged`() {
        val source = AlphaMask.empty(10, 10)

        MaskEdits.brush(source, NormalizedPoint(0.5f, 0.5f), radiusFraction = 0.2f, add = true)

        assertEquals(0, source.opaqueCount())
    }

    @Test
    fun `brush stroke equals folding brush over the same centres`() {
        val start = AlphaMask.empty(24, 16)

        val folded = strokeCenters().fold(start) { current, center -> MaskEdits.brush(current, center, radiusFraction = 0.1f, add = true) }
        val stroked = MaskEdits.brushStroke(start, strokeCenters(), radiusFraction = 0.1f, add = true)

        assertTrue(stroked.opaqueCount() > 0)
        assertContentEquals(folded.alpha, stroked.alpha)
    }

    @Test
    fun `brush stroke erases like folding brush`() {
        val start = opaque(24, 16)

        val folded = strokeCenters().fold(start) { current, center -> MaskEdits.brush(current, center, radiusFraction = 0.1f, add = false) }
        val stroked = MaskEdits.brushStroke(start, strokeCenters(), radiusFraction = 0.1f, add = false)

        assertTrue(stroked.opaqueCount() < start.opaqueCount())
        assertContentEquals(folded.alpha, stroked.alpha)
    }

    @Test
    fun `brush stroke leaves its input unchanged`() {
        val source = MaskEdits.brush(AlphaMask.empty(24, 16), NormalizedPoint(0.5f, 0.5f), radiusFraction = 0.1f, add = true)
        val before = source.alpha.copyOf()

        val stroked = MaskEdits.brushStroke(source, strokeCenters(), radiusFraction = 0.1f, add = false)

        assertContentEquals(before, source.alpha)
        assertNotSame(source.alpha, stroked.alpha)
    }

    @Test
    fun `brush stroke without centres changes nothing`() {
        val source = MaskEdits.brush(AlphaMask.empty(24, 16), NormalizedPoint(0.5f, 0.5f), radiusFraction = 0.1f, add = true)

        val stroked = MaskEdits.brushStroke(source, emptyList(), radiusFraction = 0.1f, add = false)

        assertContentEquals(source.alpha, stroked.alpha)
        assertNotSame(source.alpha, stroked.alpha)
    }

    @Test
    fun `lasso fills the pixels whose centres fall inside`() {
        val filled = MaskEdits.lasso(AlphaMask.empty(10, 10), tenths(2, 2, 6, 2, 6, 6, 2, 6), add = true)

        assertEquals(16, filled.opaqueCount())
        assertEquals(255, filled[2, 2])
        assertEquals(255, filled[5, 5])
        assertEquals(0, filled[6, 5])
        assertEquals(0, filled[1, 2])
    }

    @Test
    fun `lasso samples pixel centres rather than corners`() {
        val filled = MaskEdits.lasso(AlphaMask.empty(10, 10), halfPixelSquare(), add = true)

        for (y in 0 until 10) {
            for (x in 0 until 10) {
                val inside = x in 2..5 && y in 2..5
                assertEquals(if (inside) 255 else 0, filled[x, y], "pixel $x $y")
            }
        }
    }

    @Test
    fun `lasso leaves a hole where a loop winds twice`() {
        val outerThenInnerSameDirection =
            tenths(1, 1, 9, 1, 9, 9, 1, 9, 1, 5, 3, 5, 3, 3, 7, 3, 7, 7, 3, 7, 3, 5, 1, 5)

        val filled = MaskEdits.lasso(AlphaMask.empty(10, 10), outerThenInnerSameDirection, add = true)

        assertEquals(48, filled.opaqueCount())
        assertEquals(0, filled[5, 5])
        assertEquals(0, filled[3, 3])
        assertEquals(255, filled[2, 5])
        assertEquals(255, filled[7, 5])
        assertEquals(0, filled[0, 0])
    }

    @Test
    fun `lasso subtracts when not adding`() {
        val cleared = MaskEdits.lasso(opaque(10, 10), tenths(2, 2, 6, 2, 6, 6, 2, 6), add = false)

        assertEquals(100 - 16, cleared.opaqueCount())
        assertEquals(0, cleared[3, 3])
        assertEquals(255, cleared[1, 1])
    }

    @Test
    fun `lasso leaves its input unchanged`() {
        val source = opaque(10, 10)
        val before = source.alpha.copyOf()

        val cleared = MaskEdits.lasso(source, tenths(2, 2, 6, 2, 6, 6, 2, 6), add = false)

        assertEquals(100 - 16, cleared.opaqueCount())
        assertContentEquals(before, source.alpha)
        assertNotSame(source.alpha, cleared.alpha)
    }

    @Test
    fun `lasso keeps what was already outside the outline`() {
        val start = MaskEdits.brush(AlphaMask.empty(10, 10), NormalizedPoint(0.85f, 0.85f), radiusFraction = 0.1f, add = true)

        val filled = MaskEdits.lasso(start, tenths(2, 2, 6, 2, 6, 6, 2, 6), add = true)

        assertEquals(start.opaqueCount() + 16, filled.opaqueCount())
    }

    @Test
    fun `lasso with fewer than three points changes nothing`() {
        val filled = MaskEdits.lasso(AlphaMask.empty(4, 4), tenths(1, 1, 9, 9), add = true)

        assertEquals(0, filled.opaqueCount())
    }

    @Test
    fun `lasso with fewer than three points keeps existing content`() {
        val source = MaskEdits.brush(AlphaMask.empty(10, 10), NormalizedPoint(0.5f, 0.5f), radiusFraction = 0.2f, add = true)

        for (add in listOf(true, false)) {
            for (polygon in listOf(emptyList(), tenths(5, 5), tenths(2, 2, 8, 8))) {
                val result = MaskEdits.lasso(source, polygon, add = add)

                assertContentEquals(source.alpha, result.alpha, "add $add with ${polygon.size} points")
                assertNotSame(source.alpha, result.alpha)
            }
        }
    }

    @Test
    fun `feather spreads a single pixel over its neighbours`() {
        val single = AlphaMask(5, 5, ByteArray(25) { if (it == 12) 0xFF.toByte() else 0 })

        val feathered = MaskEdits.feather(single)

        for (y in 1..3) {
            for (x in 1..3) {
                assertEquals(28, feathered[x, y], "pixel $x $y")
            }
        }
        assertEquals(0, feathered[0, 0])
        assertEquals(0, feathered[4, 2])
    }

    @Test
    fun `feather softens a hard edge`() {
        val feathered = MaskEdits.feather(maskOf(4, 1, 255, 255, 0, 0))

        assertContentEquals(bytesOf(255, 170, 85, 0), feathered.alpha)
    }

    @Test
    fun `feather keeps an opaque mask opaque`() {
        assertEquals(36, MaskEdits.feather(opaque(6, 6)).opaqueCount())
    }

    @Test
    fun `feather by zero returns a copy`() {
        val source = maskOf(2, 1, 255, 0)

        val copy = MaskEdits.feather(source, radiusPx = 0)

        assertContentEquals(source.alpha, copy.alpha)
        assertNotSame(source.alpha, copy.alpha)
    }

    @Test
    fun `feather leaves its input unchanged`() {
        val source = AlphaMask(5, 5, ByteArray(25) { if (it == 12) 0xFF.toByte() else 0 })
        val before = source.alpha.copyOf()

        val feathered = MaskEdits.feather(source)

        assertEquals(28, feathered[2, 2])
        assertContentEquals(before, source.alpha)
        assertNotSame(source.alpha, feathered.alpha)
    }

    @Test
    fun `feather treats a radius beyond the long edge as the long edge`() {
        val source = maskOf(4, 2, 255, 255, 0, 0, 255, 0, 0, 0)

        val oversized = MaskEdits.feather(source, radiusPx = 1000)

        assertContentEquals(MaskEdits.feather(source, radiusPx = 4).alpha, oversized.alpha)
    }

    @Test
    fun `feather accepts the largest radius without overflowing`() {
        val source = maskOf(4, 2, 255, 255, 0, 0, 255, 0, 0, 0)

        val feathered = MaskEdits.feather(source, radiusPx = Int.MAX_VALUE)

        assertContentEquals(MaskEdits.feather(source, radiusPx = 4).alpha, feathered.alpha)
    }
}

private fun maskOf(
    width: Int,
    height: Int,
    vararg values: Int,
): AlphaMask = AlphaMask(width, height, bytesOf(*values))

private fun bytesOf(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

private fun opaque(
    width: Int,
    height: Int,
): AlphaMask = AlphaMask(width, height, ByteArray(width * height) { 0xFF.toByte() })

private fun AlphaMask.opaqueCount(): Int = alpha.count { (it.toInt() and 0xFF) == 255 }

/** Stroke points on a 24 by 16 mask: a bend, a dab on top of the previous one, and two that overhang the edge. */
private fun strokeCenters(): List<NormalizedPoint> =
    listOf(
        NormalizedPoint(0.1f, 0.2f),
        NormalizedPoint(0.3f, 0.4f),
        NormalizedPoint(0.32f, 0.42f),
        NormalizedPoint(0.9f, 0.8f),
        NormalizedPoint(1.05f, 1.05f),
        NormalizedPoint(-0.05f, 0.5f),
    )

/** A square from (2.5, 2.5) to (6.5, 6.5) in pixels on a 10 by 10 mask, so its edges run through pixel centres. */
private fun halfPixelSquare(): List<NormalizedPoint> =
    listOf(
        NormalizedPoint(0.25f, 0.25f),
        NormalizedPoint(0.65f, 0.25f),
        NormalizedPoint(0.65f, 0.65f),
        NormalizedPoint(0.25f, 0.65f),
    )

/** Polygon points given as x, y pairs in tenths of the mask. */
private fun tenths(vararg coordinates: Int): List<NormalizedPoint> =
    coordinates.toList().chunked(2) { (x, y) -> NormalizedPoint(x / 10f, y / 10f) }
