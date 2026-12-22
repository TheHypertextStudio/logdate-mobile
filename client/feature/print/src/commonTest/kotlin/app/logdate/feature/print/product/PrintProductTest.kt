package app.logdate.feature.print.product

import app.logdate.feature.print.card.BackLayout
import app.logdate.feature.print.card.FrontLayout
import app.logdate.feature.print.card.FrontStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PrintProductTest {
    private val card = PrintProducts.Postcard

    @Test
    fun postcardPagesAreTheSizeThePrinterAsksFor() {
        assertEquals(1875, card.pageWidthPx)
        assertEquals(1275, card.pageHeightPx)
    }

    @Test
    fun messageStaysInsideTheCutAndClearOfTheAddress() {
        val back = BackLayout.of(card)

        assertTrue(back.message.left >= card.safe.left && back.message.bottom <= card.safe.bottom + TOLERANCE)
        assertTrue(back.message.right < back.address.left)
    }

    @Test
    fun captionsStayInsideTheCut() {
        for (style in FrontStyle.entries) {
            for (isUpright in listOf(false, true)) {
                val front = FrontLayout.of(style, hasCaption = true, isUpright = isUpright)
                val safe = front.trim.inset(card.safeMargin)

                assertTrue(front.caption.left >= safe.left && front.caption.right <= safe.right + TOLERANCE, "$style $isUpright")
                assertTrue(front.caption.top >= safe.top && front.caption.bottom <= safe.bottom + TOLERANCE, "$style $isUpright")
            }
        }
    }

    @Test
    fun edgeToEdgePicturesCoverTheBleed() {
        val front = FrontLayout.of(FrontStyle.EdgeToEdge, hasCaption = false, isUpright = false)

        assertEquals(card.page, front.photo)
    }

    @Test
    fun uprightPicturesGetAnUprightCard() {
        val front = FrontLayout.of(FrontStyle.EdgeToEdge, hasCaption = false, isUpright = true)

        assertTrue(front.page.height > front.page.width)
    }

    @Test
    fun framedCaptionsSitUnderThePicture() {
        val front = FrontLayout.of(FrontStyle.Framed, hasCaption = true, isUpright = false)

        assertTrue(front.caption.top >= front.photo.bottom)
    }

    private companion object {
        const val TOLERANCE = 0.001f
    }
}
