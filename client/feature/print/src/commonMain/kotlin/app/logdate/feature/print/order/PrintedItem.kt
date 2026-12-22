package app.logdate.feature.print.order

import app.logdate.feature.print.book.BookDraft
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.product.PrintProduct
import app.logdate.feature.print.product.PrintProducts
import app.logdate.feature.print.stickers.StickerSheetDraft
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What an order prints, as it was when it was ordered, so it can be shown and ordered again. */
@Serializable
sealed interface PrintedItem {
    /** The pages a printer needs for it. */
    val product: PrintProduct

    @Serializable
    @SerialName("postcard")
    data class Postcard(
        val card: PostcardDraft,
    ) : PrintedItem {
        override val product: PrintProduct get() = PrintProducts.Postcard
    }

    @Serializable
    @SerialName("stickers")
    data class Stickers(
        val sheet: StickerSheetDraft,
    ) : PrintedItem {
        override val product: PrintProduct get() = PrintProducts.stickerSheets(sheet.sheets.size)
    }

    @Serializable
    @SerialName("book")
    data class Book(
        val book: BookDraft,
    ) : PrintedItem {
        override val product: PrintProduct get() = PrintProducts.photoBook(book.pages.size)
    }
}
