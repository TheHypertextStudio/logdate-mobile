package app.logdate.feature.print.stickers

import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.feature.print.card.drawPage
import app.logdate.feature.print.card.printPdf
import app.logdate.feature.print.product.PrintProducts
import app.logdate.ui.theme.PrintedColors
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * Draws [draft] into a PDF with one page for each sheet, and a cutting line around every sticker.
 *
 * Returns null when a sticker is missing from [stickers], because a sheet with a gap must not be printed.
 */
internal suspend fun stickerSheetFile(
    draft: StickerSheetDraft,
    stickers: Map<Uuid, CutSticker>,
): ByteArray? {
    if (draft.items.isEmpty() || draft.stickers.any { it.id !in stickers }) return null
    val product = PrintProducts.stickerSheets(draft.sheets.size)
    val pages =
        draft.sheets.map { sheet ->
            val cuts = sheet.map { placed -> placed.cutLine(stickers.getValue(placed.item.sticker)) }
            product.drawPage(LayoutDirection.Ltr, cuts) {
                drawRect(PrintedColors.paper)
                sheet.forEach { placed -> drawPlaced(placed, stickers.getValue(placed.item.sticker), product.dotsPerInch.toFloat()) }
            }
        }
    return printPdf(product, pages)
}

private fun DrawScope.drawPlaced(
    placed: PlacedSticker,
    sticker: CutSticker,
    scale: Float,
) = drawImage(
    sticker.image,
    dstOffset = IntOffset((placed.area.left * scale).roundToInt(), (placed.area.top * scale).roundToInt()),
    dstSize = IntSize((placed.area.width * scale).roundToInt(), (placed.area.height * scale).roundToInt()),
    filterQuality = FilterQuality.High,
)

/** The cut in inches on the sheet. */
private fun PlacedSticker.cutLine(sticker: CutSticker): FloatArray =
    FloatArray(sticker.cut.size) { index ->
        if (index % 2 == 0) area.left + sticker.cut[index] * area.width else area.top + sticker.cut[index] * area.height
    }
