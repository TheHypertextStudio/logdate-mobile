package app.logdate.client.stickerkit.contour

/** Grows and shrinks the filled region by Euclidean radii, measured with [DistanceTransform]. */
internal object Morphology {
    private const val MILLI_SQUARED: Long = 1_000_000L

    /** Fills every cell within [radiusMilli] thousandths of a cell of a filled cell. */
    fun dilate(
        grid: BinaryGrid,
        radiusMilli: Long,
    ) {
        val distances = DistanceTransform.squared(grid, feature = true)
        val limit = radiusMilli * radiusMilli
        for (i in grid.cells.indices) {
            if (distances[i] * MILLI_SQUARED <= limit) grid.cells[i] = true
        }
    }

    /** Empties every filled cell within [radius] whole cells of an empty cell. */
    fun erode(
        grid: BinaryGrid,
        radius: Int,
    ) {
        val distances = DistanceTransform.squared(grid, feature = false)
        val limit = radius.toLong() * radius
        for (i in grid.cells.indices) {
            if (grid.cells[i] && distances[i] <= limit) grid.cells[i] = false
        }
    }
}
