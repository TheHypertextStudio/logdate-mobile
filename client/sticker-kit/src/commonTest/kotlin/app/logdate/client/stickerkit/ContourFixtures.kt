package app.logdate.client.stickerkit

/** Masks built from integer geometry, identical on every platform. */
internal object ContourFixtures {
    private const val OPAQUE: Byte = -1

    fun mask(
        width: Int,
        height: Int,
        covered: (x: Int, y: Int) -> Boolean,
    ): AlphaMask {
        val alpha = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (covered(x, y)) alpha[y * width + x] = OPAQUE
            }
        }
        return AlphaMask(width, height, alpha)
    }

    fun inDisk(
        x: Int,
        y: Int,
        cx: Int,
        cy: Int,
        r: Int,
    ): Boolean = (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r

    fun inEllipse(
        x: Int,
        y: Int,
        cx: Int,
        cy: Int,
        rx: Int,
        ry: Int,
    ): Boolean {
        val dx = (x - cx).toLong()
        val dy = (y - cy).toLong()
        return dx * dx * ry * ry + dy * dy * rx * rx <= rx.toLong() * rx * ry * ry
    }

    fun inTriangle(
        x: Int,
        y: Int,
        ax: Int,
        ay: Int,
        bx: Int,
        by: Int,
        cx: Int,
        cy: Int,
    ): Boolean {
        val first = edgeSide(x, y, ax, ay, bx, by)
        val second = edgeSide(x, y, bx, by, cx, cy)
        val third = edgeSide(x, y, cx, cy, ax, ay)
        val hasNegative = first < 0 || second < 0 || third < 0
        val hasPositive = first > 0 || second > 0 || third > 0
        return !(hasNegative && hasPositive)
    }

    private fun edgeSide(
        x: Int,
        y: Int,
        fromX: Int,
        fromY: Int,
        toX: Int,
        toY: Int,
    ): Long = (toX - fromX).toLong() * (y - fromY) - (toY - fromY).toLong() * (x - fromX)

    /** Even-odd test against a polygon with integer corners, without division. */
    fun inPolygon(
        x: Int,
        y: Int,
        xs: IntArray,
        ys: IntArray,
    ): Boolean {
        var inside = false
        var previous = xs.size - 1
        for (i in xs.indices) {
            if ((ys[i] > y) != (ys[previous] > y)) {
                val left = (x - xs[i]).toLong() * (ys[previous] - ys[i])
                val right = (xs[previous] - xs[i]).toLong() * (y - ys[i])
                val beforeEdge = if (ys[previous] > ys[i]) left < right else left > right
                if (beforeEdge) inside = !inside
            }
            previous = i
        }
        return inside
    }

    /**
     * [columns] by [rows] disks of [radius] pixels, [spacing] pixels apart, with the first disk
     * centred [margin] pixels from the top-left corner. The disks stay separate pieces while an
     * outline of up to about [spacing] / 4 pixels grows around them.
     */
    fun diskLattice(
        width: Int,
        height: Int,
        spacing: Int,
        margin: Int,
        columns: Int = 8,
        rows: Int = 5,
        radius: Int = 6,
    ): AlphaMask {
        fun centre(
            position: Int,
            count: Int,
        ) = margin + ((position - margin + spacing / 2) / spacing).coerceIn(0, count - 1) * spacing
        return mask(width, height) { x, y -> inDisk(x, y, centre(x, columns), centre(y, rows), radius) }
    }

    /** A five-point star on a 1024 pixel canvas, with tips of 36 degrees. */
    fun star(): AlphaMask {
        val xs = intArrayOf(512, 618, 930, 683, 771, 512, 253, 341, 94, 406)
        val ys = intArrayOf(100, 394, 404, 596, 896, 720, 896, 596, 404, 394)
        return mask(1024, 1024) { x, y -> inPolygon(x, y, xs, ys) }
    }

    /** A body, a head, two pointed ears and a tail at 800 by 700 pixels. */
    fun cat(): AlphaMask =
        mask(800, 700) { x, y ->
            inEllipse(x, y, 400, 470, 300, 210) ||
                inDisk(x, y, 400, 250, 170) ||
                inTriangle(x, y, 250, 200, 300, 60, 360, 150) ||
                inTriangle(x, y, 440, 150, 500, 60, 550, 200) ||
                inEllipse(x, y, 700, 560, 90, 30)
        }

    /**
     * A body, a head, a separate ball, a ring and scattered noise at 300 by 200 pixels, so the
     * working grid is downscaled and every branch of the pipeline runs.
     */
    fun golden(): AlphaMask {
        var seed = 2026L
        return mask(300, 200) { x, y ->
            seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
            inEllipse(x, y, 100, 115, 72, 55) ||
                inDisk(x, y, 168, 68, 34) ||
                inDisk(x, y, 262, 160, 22) ||
                (inDisk(x, y, 250, 45, 24) && !inDisk(x, y, 250, 45, 12)) ||
                seed % 997L == 0L
        }
    }
}
