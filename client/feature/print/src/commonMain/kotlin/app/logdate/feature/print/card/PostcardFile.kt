package app.logdate.feature.print.card

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.feature.print.product.PrintProduct
import app.logdate.feature.print.product.PrintProducts

/**
 * Draws [draft] into a two-page PDF at the size and sharpness a printer needs.
 *
 * The address side is left blank where the address goes: a printer fills it in, and someone who
 * prints the file at home writes it by hand.
 */
suspend fun postcardFile(
    draft: PostcardDraft,
    photo: Painter,
    painter: PostcardPainter,
    layoutDirection: LayoutDirection,
    product: PrintProduct = PrintProducts.Postcard,
): ByteArray {
    val scale = product.dotsPerInch.toFloat()
    val isUpright = photo.aspectRatio < 1f
    val front =
        product.drawPage(layoutDirection) {
            val layout = FrontLayout.of(draft.style, draft.caption.isNotBlank(), isUpright, product)
            if (isUpright) {
                // Turns the upright card a quarter to the left so it lies on the wide page.
                translate(left = 0f, top = size.height) {
                    rotate(degrees = -90f, pivot = Offset.Zero) {
                        with(painter) { drawFront(draft, photo, layout, scale) }
                    }
                }
            } else {
                with(painter) { drawFront(draft, photo, layout, scale) }
            }
        }
    val back =
        product.drawPage(layoutDirection) {
            with(painter) { drawBack(draft.message, draft.messageStyle, marks = null, BackLayout.of(product), scale) }
        }
    return printPdf(product, listOf(front, back))
}

internal suspend fun PrintProduct.drawPage(
    layoutDirection: LayoutDirection,
    cuts: List<FloatArray> = emptyList(),
    draw: DrawScope.() -> Unit,
): PrintPage {
    val image = ImageBitmap(pageWidthPx, pageHeightPx)
    CanvasDrawScope().draw(Density(1f), layoutDirection, Canvas(image), Size(pageWidthPx.toFloat(), pageHeightPx.toFloat()), draw)
    return PrintPage(image.toJpeg(), pageWidthPx, pageHeightPx, cuts)
}

/** The picture as a JPEG with nothing in it but the picture. */
internal expect suspend fun ImageBitmap.toJpeg(): ByteArray
