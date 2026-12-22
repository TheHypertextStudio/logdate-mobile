package app.logdate.client.stickerkit.contour

import app.logdate.client.stickerkit.AlphaMask

/**
 * The artwork's alpha reduced to a small binary grid. Each cell covers a [factor] by [factor]
 * block of artwork pixels and is filled when any pixel in the block reaches
 * [ALPHA_THRESHOLD], so thin parts such as whiskers survive the reduction. An empty border of
 * [padding] cells leaves room for the outline to grow.
 */
internal class WorkingGrid(
    val grid: BinaryGrid,
    val factor: Int,
    val padding: Int,
) {
    companion object {
        const val MAX_LONG_EDGE: Int = 256
        const val ALPHA_THRESHOLD: Int = 128

        /** Artwork pixels per cell edge, so the long edge fits in [MAX_LONG_EDGE] cells. */
        fun factorFor(
            width: Int,
            height: Int,
        ): Int = maxOf(1, (maxOf(width, height) + MAX_LONG_EDGE - 1) / MAX_LONG_EDGE)

        fun cellsFor(
            pixels: Int,
            factor: Int,
        ): Int = (pixels + factor - 1) / factor

        fun from(
            mask: AlphaMask,
            factor: Int,
            padding: Int,
        ): WorkingGrid {
            val grid =
                BinaryGrid(
                    width = cellsFor(mask.width, factor) + 2 * padding,
                    height = cellsFor(mask.height, factor) + 2 * padding,
                )
            for (y in 0 until mask.height) {
                val cellY = y / factor + padding
                val row = y * mask.width
                for (x in 0 until mask.width) {
                    if ((mask.alpha[row + x].toInt() and 0xFF) >= ALPHA_THRESHOLD) {
                        grid[x / factor + padding, cellY] = true
                    }
                }
            }
            return WorkingGrid(grid, factor, padding)
        }
    }
}
