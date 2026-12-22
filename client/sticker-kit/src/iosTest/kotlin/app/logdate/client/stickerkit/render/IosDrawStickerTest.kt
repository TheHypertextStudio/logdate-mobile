package app.logdate.client.stickerkit.render

import kotlin.test.Test

class IosDrawStickerTest {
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
