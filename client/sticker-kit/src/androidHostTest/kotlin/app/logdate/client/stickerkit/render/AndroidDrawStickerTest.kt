package app.logdate.client.stickerkit.render

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test

/** Runs the shared probes on Android's own renderer through Robolectric's native graphics, on the host JVM only. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidDrawStickerTest {
    @Test
    fun `a die cut sticker draws artwork over a white border over a shadow`() = StickerRenderingChecks.dieCutLayers()

    @Test
    fun `without a shadow no translucent dark pixels are drawn`() = StickerRenderingChecks.shadowToggle()

    @Test
    fun `a circle holds the whole artwork`() = StickerRenderingChecks.circleHoldsWholeArtwork()

    @Test
    fun `every shape keeps the corners of the artwork`() = StickerRenderingChecks.everyShapeKeepsTheArtworkCorners()

    @Test
    fun `no shape shadows the artwork silhouette`() = StickerRenderingChecks.noShapeShadowsSilhouette()

    @Test
    fun `tilt rotates the sticker around its center`() = StickerRenderingChecks.tiltRotatesAroundCenter()
}
