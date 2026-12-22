package app.logdate.client.stickerkit.contour

/**
 * Exact squared Euclidean distance transform (Felzenszwalb and Huttenlocher, "Distance
 * Transforms of Sampled Functions", 2012). Every cell learns its squared distance to the
 * nearest feature cell: one pass down each column, then one along each row, each taking the
 * lower envelope of parabolas. Parabola intersections are compared as fractions in Long
 * arithmetic instead of floating point, so JVM and Kotlin/Native produce identical results.
 */
internal object DistanceTransform {
    /** Larger than any squared distance on a working grid, and small enough that products of it never overflow. */
    const val FAR: Long = 1L shl 40

    fun squared(
        grid: BinaryGrid,
        feature: Boolean,
    ): LongArray {
        val width = grid.width
        val height = grid.height
        val out = LongArray(width * height) { if (grid.cells[it] == feature) 0L else FAR }
        val scratch = Scratch(maxOf(width, height))
        for (x in 0 until width) {
            for (y in 0 until height) scratch.f[y] = out[y * width + x]
            scratch.transform(height)
            for (y in 0 until height) out[y * width + x] = scratch.d[y]
        }
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) scratch.f[x] = out[row + x]
            scratch.transform(width)
            for (x in 0 until width) out[row + x] = scratch.d[x]
        }
        return out
    }

    /**
     * Buffers for one 1D transform. Envelope boundary k is the fraction zNum[k] / zDen[k]; a
     * zero denominator marks negative infinity (zNum -1) or positive infinity (zNum 1).
     */
    private class Scratch(
        size: Int,
    ) {
        val f = LongArray(size)
        val d = LongArray(size)
        private val v = IntArray(size)
        private val zNum = LongArray(size + 1)
        private val zDen = LongArray(size + 1)

        fun transform(n: Int) {
            if (n == 0) return
            buildEnvelope(n)
            var k = 0
            for (q in 0 until n) {
                while (boundaryBefore(k + 1, q)) k++
                val offset = (q - v[k]).toLong()
                d[q] = offset * offset + f[v[k]]
            }
        }

        private fun buildEnvelope(n: Int) {
            var k = 0
            v[0] = 0
            setInfinity(0, negative = true)
            setInfinity(1, negative = false)
            for (q in 1 until n) {
                var num = intersection(q, v[k])
                var den = 2L * (q - v[k])
                while (atOrBeforeBoundary(num, den, k)) {
                    k--
                    num = intersection(q, v[k])
                    den = 2L * (q - v[k])
                }
                k++
                v[k] = q
                zNum[k] = num
                zDen[k] = den
                setInfinity(k + 1, negative = false)
            }
        }

        /** Numerator of the position where the parabolas rooted at [q] and [p] cross; the denominator is 2 * (q - p). */
        private fun intersection(
            q: Int,
            p: Int,
        ): Long = (f[q] + q.toLong() * q) - (f[p] + p.toLong() * p)

        private fun setInfinity(
            k: Int,
            negative: Boolean,
        ) {
            zNum[k] = if (negative) -1L else 1L
            zDen[k] = 0L
        }

        /** True when num / den lies at or before boundary [k]. */
        private fun atOrBeforeBoundary(
            num: Long,
            den: Long,
            k: Int,
        ): Boolean {
            if (zDen[k] == 0L) return zNum[k] > 0L
            return num * zDen[k] <= zNum[k] * den
        }

        /** True when boundary [k] lies strictly before position [q]. */
        private fun boundaryBefore(
            k: Int,
            q: Int,
        ): Boolean {
            if (zDen[k] == 0L) return zNum[k] < 0L
            return zNum[k] < q.toLong() * zDen[k]
        }
    }
}
