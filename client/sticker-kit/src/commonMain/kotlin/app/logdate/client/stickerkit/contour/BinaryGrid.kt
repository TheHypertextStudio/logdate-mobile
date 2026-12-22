package app.logdate.client.stickerkit.contour

/** A row-major grid of filled and empty cells; each contour step edits it in place. */
internal class BinaryGrid(
    val width: Int,
    val height: Int,
) {
    val cells: BooleanArray = BooleanArray(width * height)

    operator fun get(
        x: Int,
        y: Int,
    ): Boolean = cells[y * width + x]

    operator fun set(
        x: Int,
        y: Int,
        filled: Boolean,
    ) {
        cells[y * width + x] = filled
    }

    fun isEmpty(): Boolean = cells.none { it }

    fun filledCount(): Int = cells.count { it }
}
