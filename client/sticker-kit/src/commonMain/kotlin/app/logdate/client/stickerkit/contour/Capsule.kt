package app.logdate.client.stickerkit.contour

/**
 * Fills every cell within a radius of a line segment, tested exactly in Long arithmetic. The
 * outermost ring of the grid is never filled, so later steps can rely on an empty border.
 */
internal object Capsule {
    fun fill(
        grid: BinaryGrid,
        link: Link,
        radius: Int,
    ) {
        val radiusSquared = radius.toLong() * radius
        val minX = maxOf(1, minOf(link.fromX, link.toX) - radius)
        val maxX = minOf(grid.width - 2, maxOf(link.fromX, link.toX) + radius)
        val minY = maxOf(1, minOf(link.fromY, link.toY) - radius)
        val maxY = minOf(grid.height - 2, maxOf(link.fromY, link.toY) + radius)
        for (y in minY..maxY) {
            for (x in minX..maxX) {
                if (withinRadius(x, y, link, radiusSquared)) grid[x, y] = true
            }
        }
    }

    private fun withinRadius(
        x: Int,
        y: Int,
        link: Link,
        radiusSquared: Long,
    ): Boolean {
        val dx = (link.toX - link.fromX).toLong()
        val dy = (link.toY - link.fromY).toLong()
        val px = (x - link.fromX).toLong()
        val py = (y - link.fromY).toLong()
        val lengthSquared = dx * dx + dy * dy
        val along = px * dx + py * dy
        if (lengthSquared == 0L || along <= 0L) return px * px + py * py <= radiusSquared
        if (along >= lengthSquared) {
            val qx = px - dx
            val qy = py - dy
            return qx * qx + qy * qy <= radiusSquared
        }
        val cross = px * dy - py * dx
        return cross * cross <= radiusSquared * lengthSquared
    }
}
