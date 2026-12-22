package app.logdate.feature.print.card

import app.logdate.feature.print.product.PrintArea
import app.logdate.feature.print.product.PrintProduct
import app.logdate.feature.print.product.PrintProducts

/**
 * Where things go on the front of a card.
 *
 * An upright picture gets an upright card. The print file still holds it on its side, because every
 * page of a file has to be the same shape.
 */
data class FrontLayout(
    val page: PrintArea,
    val trim: PrintArea,
    val photo: PrintArea,
    val caption: PrintArea,
) {
    companion object {
        /** Room on the paper under a framed picture for one line of caption. */
        private const val FRAMED_CAPTION_HEIGHT = 0.4f
        private const val EDGE_CAPTION_HEIGHT = 0.9f

        fun of(
            style: FrontStyle,
            hasCaption: Boolean,
            isUpright: Boolean,
            product: PrintProduct = PrintProducts.Postcard,
        ): FrontLayout {
            val page = if (isUpright) product.page.turned() else product.page
            val trim = page.inset(product.bleed)
            val safe = trim.inset(product.safeMargin)
            return when (style) {
                FrontStyle.EdgeToEdge -> {
                    FrontLayout(
                        page = page,
                        trim = trim,
                        photo = page,
                        caption = safe.copy(top = safe.bottom - EDGE_CAPTION_HEIGHT, height = EDGE_CAPTION_HEIGHT),
                    )
                }

                FrontStyle.Framed -> {
                    val captionHeight = if (hasCaption) FRAMED_CAPTION_HEIGHT else 0f
                    val photo = safe.copy(height = safe.height - captionHeight)
                    FrontLayout(
                        page = page,
                        trim = trim,
                        photo = photo,
                        caption = safe.copy(top = photo.bottom, height = captionHeight),
                    )
                }
            }
        }

        private fun PrintArea.turned() = PrintArea(0f, 0f, height, width)
    }
}

/** Where things go on the back: the message on the left, and the address where the printer wants it. */
data class BackLayout(
    val page: PrintArea,
    val trim: PrintArea,
    val message: PrintArea,
    val address: PrintArea,
) {
    companion object {
        private const val GAP = 0.3f

        fun of(product: PrintProduct = PrintProducts.Postcard): BackLayout {
            val address = requireNotNull(product.addressArea) { "${product.id} has no room for an address" }
            return BackLayout(
                page = product.page,
                trim = product.trim,
                message = product.safe.copy(width = address.left - GAP - product.safe.left),
                address = address,
            )
        }
    }
}

/**
 * How many of a picture's own pixels land on each printed inch. Below [BLURRY_DOTS_PER_INCH] a
 * print looks soft at reading distance.
 */
fun printedDotsPerInch(
    placement: PhotoPlacement,
    frame: PrintArea,
    photoWidthPx: Float,
    photoHeightPx: Float,
): Float = photoWidthPx / placement.pictureArea(frame, photoWidthPx / photoHeightPx).width

const val BLURRY_DOTS_PER_INCH = 150f
