@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.card.THUMB_PX
import app.logdate.feature.print.card.rememberCardPhoto
import app.logdate.feature.print.card.rememberPhotoSample
import app.logdate.feature.print.card.rememberPostcardPainter
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintedItem
import app.logdate.feature.print.theme.PrintTheme

/** Gives [content] the colors of what was ordered, and a way to show the thing itself. */
@Composable
internal fun OnOrder(
    order: PrintOrder,
    content: @Composable (stage: @Composable (Modifier, StageRoom) -> Unit) -> Unit,
) {
    when (val item = order.item) {
        is PrintedItem.Postcard -> OnPostcard(item.card, order, content)
    }
}

@Composable
private fun OnPostcard(
    draft: PostcardDraft,
    order: PrintOrder,
    content: @Composable (stage: @Composable (Modifier, StageRoom) -> Unit) -> Unit,
) {
    val photo = rememberCardPhoto(draft.photoUri)
    val painter = rememberPostcardPainter(MaterialTheme.typography.bodyLarge)
    val card = CardOnStage(draft, photo, painter, listOf(order.recipient.name) + order.recipient.lines())
    PrintTheme(rememberPhotoSample(draft.photoUri)) {
        content { modifier, room -> PostcardStage(card, room, modifier) }
    }
}

/** A small picture of what was ordered. */
@Composable
internal fun OrderThumb(item: PrintedItem) {
    when (item) {
        is PrintedItem.Postcard -> {
            val painter = rememberPostcardPainter(MaterialTheme.typography.bodyLarge)
            CardFront(item.card, rememberCardPhoto(item.card.photoUri, THUMB_PX), painter, Modifier.floating())
        }
    }
}
