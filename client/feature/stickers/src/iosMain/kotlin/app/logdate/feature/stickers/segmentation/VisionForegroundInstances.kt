package app.logdate.feature.stickers.segmentation

import app.logdate.client.stickerkit.AlphaMask
import app.logdate.feature.stickers.vision.VisionForegroundSession

/** Adapts the bridge's [VisionForegroundSession] to [ForegroundInstances]; closing it closes the bridge session. */
internal class VisionForegroundInstances(
    private val session: VisionForegroundSession,
    private val width: Int,
    private val height: Int,
) : ForegroundInstances {
    override val labels: List<Int>
        get() = session.instanceLabels

    override fun labelAt(point: NormalizedPoint): Int? = session.labelAt(point.x, point.y)

    override fun mask(labels: Set<Int>): Result<AlphaMask> = session.mask(labels).map { AlphaMask(width, height, it) }

    override fun close() = session.close()
}
