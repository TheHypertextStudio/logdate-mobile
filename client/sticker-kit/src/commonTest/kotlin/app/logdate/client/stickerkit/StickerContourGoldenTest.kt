package app.logdate.client.stickerkit

import app.logdate.client.stickerkit.contour.EdgeSplit
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The same mask must give the same outline on every platform. `commonTest` runs on the
 * desktop JVM, the Android host JVM and the iOS simulator, so all three compare against the
 * same recorded fingerprints. Record them once from `desktopTest` when [StickerContour.ALGORITHM_VERSION]
 * changes; never edit them to make an unrelated change pass.
 *
 * Each entry also records how many points [EdgeSplit] inserts before smoothing, so the comments
 * below about which masks split corners are checked by the test rather than assumed.
 */
class StickerContourGoldenTest {
    @Test
    fun `golden masks produce the recorded outlines on every platform`() {
        assertRecorded(ContourFixtures.golden(), EXPECTED)
    }

    @Test
    fun `pointed star masks produce the recorded outlines on every platform`() {
        assertRecorded(ContourFixtures.star(), STAR)
    }

    @Test
    fun `square masks produce the recorded outlines on every platform`() {
        assertRecorded(ContourFixtures.mask(1024, 1024) { _, _ -> true }, SQUARE)
    }

    @Test
    fun `rectangle masks produce the recorded outlines on every platform`() {
        assertRecorded(ContourFixtures.mask(300, 120) { _, _ -> true }, RECTANGLE)
    }

    private fun assertRecorded(
        mask: AlphaMask,
        expected: List<Recorded>,
    ) {
        val actual =
            expected.map { entry ->
                val outline = StickerContour.compute(mask, entry.width)
                Recorded(entry.width, insertedPoints(mask, entry.width), outline.points.size, fingerprint(outline.points))
            }

        assertEquals(expected, actual, "Record these values: $actual")
    }

    /** Points [EdgeSplit] adds to the traced loop, through the same seam [StickerContour.compute] uses. */
    private fun insertedPoints(
        mask: AlphaMask,
        width: Float,
    ): Int {
        val traced = checkNotNull(StickerContour.traceSilhouette(mask, width)) { "Nothing was traced at width $width" }
        val split = EdgeSplit.nearEnds(traced.loop, traced.radii.cutLimit)
        return (split.size - traced.loop.size) / 2
    }

    private data class Recorded(
        val width: Float,
        val inserted: Int,
        val values: Int,
        val fingerprint: Long,
    ) {
        override fun toString(): String = "Recorded(${width}f, $inserted, $values, ${fingerprint}L)"
    }

    /** FNV-1a over the raw bits of every coordinate. */
    private fun fingerprint(points: FloatArray): Long {
        var hash = FNV_OFFSET
        for (value in points) {
            val bits = value.toRawBits()
            for (shift in 0 until 32 step 8) {
                hash = hash xor ((bits ushr shift) and 0xFF).toLong()
                hash *= FNV_PRIME
            }
        }
        return hash
    }

    private companion object {
        const val FNV_OFFSET = -3750763034362895579L
        const val FNV_PRIME = 1099511628211L

        /** Recorded from desktopTest for ALGORITHM_VERSION 1 (Task 4, Step 5). The curved golden mask splits no corners. */
        val EXPECTED =
            listOf(
                Recorded(0.02f, 0, 600, 8232951115063151289L),
                Recorded(0.04f, 0, 488, 2626462008384456662L),
                Recorded(0.08f, 0, 600, 3075164293198637170L),
            )

        /** Width 0 keeps the star's 36 degree tips sharp, so the split inserts points beside them and the integer square root runs. */
        val STAR =
            listOf(
                Recorded(0f, 4, 400, 5262218582718553864L),
            )

        /** A 1024 pixel opaque square has four sharp corners, so each of its four edges gets a point at both ends: 8 inserted. */
        val SQUARE =
            listOf(
                Recorded(0.005f, 8, 96, 6631569068255730261L),
            )

        /** A 300 by 120 pixel opaque rectangle splits its four edges the same way: 8 inserted. */
        val RECTANGLE =
            listOf(
                Recorded(0.01f, 8, 96, -6523175118731370176L),
            )
    }
}
