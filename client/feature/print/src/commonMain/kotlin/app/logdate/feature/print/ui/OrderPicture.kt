@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import app.logdate.feature.print.book.BookDraft
import app.logdate.feature.print.book.rememberBookPainter
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.card.THUMB_PX
import app.logdate.feature.print.card.rememberCardPhoto
import app.logdate.feature.print.card.rememberPhotoSample
import app.logdate.feature.print.card.rememberPostcardPainter
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintedItem
import app.logdate.feature.print.stickers.StickerSheetDraft
import app.logdate.feature.print.stickers.rememberCutStickers
import app.logdate.feature.print.theme.PrintTheme
import app.logdate.ui.motion.ContentSwap

/** Gives [content] the colors of what was ordered, and a way to show the thing itself. */
@Composable
internal fun OnOrder(
    order: PrintOrder,
    content: @Composable (stage: @Composable (Modifier, StageRoom) -> Unit) -> Unit,
) {
    val shown =
        when (val item = order.item) {
            is PrintedItem.Postcard -> rememberCardOnStage(item.card, order)
            is PrintedItem.Stickers -> rememberSheetOnStage(item.sheet)
            is PrintedItem.Book -> rememberBookOnStage(item.book)
        }
    PrintTheme(shown.sample) { content(shown.stage) }
}

/**
 * Something that was ordered, ready to be shown.
 *
 * @property sample where the screen gets its colors, once it has loaded
 */
private class OnStage(
    val sample: Painter?,
    val stage: @Composable (Modifier, StageRoom) -> Unit,
)

@Composable
private fun rememberCardOnStage(
    draft: PostcardDraft,
    order: PrintOrder,
): OnStage {
    val photo = rememberCardPhoto(draft.photoUri)
    val painter = rememberPostcardPainter(MaterialTheme.typography.bodyLarge)
    val card = CardOnStage(draft, photo, painter, listOf(order.recipient.name) + order.recipient.lines())
    return OnStage(rememberPhotoSample(draft.photoUri)) { modifier, room -> PostcardStage(card, room, modifier) }
}

@Composable
private fun rememberSheetOnStage(draft: StickerSheetDraft): OnStage {
    val cuts = rememberCutStickers(draft)
    val first = draft.stickers.firstOrNull()?.let { cuts[it.id] }
    var page by rememberSaveable { mutableIntStateOf(0) }
    return OnStage(remember(first) { first?.let { BitmapPainter(it.image) } }) { modifier, _ ->
        StickerSheetStage(draft, cuts, page, onPage = { page = it }, modifier)
    }
}

@Composable
private fun rememberBookOnStage(book: BookDraft): OnStage {
    val painter = rememberBookPainter(MaterialTheme.typography.bodyLarge)
    val stage = BookOnStage(book, painter, rememberBookPhotos(book.photosNear(0)))
    return OnStage(rememberBookSample(book)) { modifier, _ -> BookStage(stage, spread = null, onSpread = {}, modifier) }
}

/** A small picture of what was ordered. */
@Composable
internal fun OrderThumb(item: PrintedItem) {
    ContentSwap(item) { shown ->
        when (shown) {
            is PrintedItem.Postcard -> {
                val painter = rememberPostcardPainter(MaterialTheme.typography.bodyLarge)
                CardFront(shown.card, rememberCardPhoto(shown.card.photoUri, THUMB_PX), painter, Modifier.floating())
            }

            is PrintedItem.Stickers -> {
                val sheet =
                    shown.sheet.sheets
                        .firstOrNull()
                        .orEmpty()
                StickerSheet(sheet, shown.sheet, rememberCutStickers(shown.sheet), height = ThumbSheetHeight)
            }

            is PrintedItem.Book -> {
                BookCoverThumb(shown.book, Modifier.size(ThumbSheetHeight).floating())
            }
        }
    }
}

private val ThumbSheetHeight = 64.dp
