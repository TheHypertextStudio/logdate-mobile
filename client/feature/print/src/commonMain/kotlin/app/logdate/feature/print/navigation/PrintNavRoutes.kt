package app.logdate.feature.print.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.book.BookDraft
import app.logdate.feature.print.book.journalSourceId
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintedItem
import app.logdate.feature.print.stickers.StickerSheetDraft
import app.logdate.feature.print.ui.BookScreen
import app.logdate.feature.print.ui.BookStart
import app.logdate.feature.print.ui.OrdersScreen
import app.logdate.feature.print.ui.PostcardMailScreen
import app.logdate.feature.print.ui.PostcardStart
import app.logdate.feature.print.ui.StickerSheetScreen
import app.logdate.feature.print.ui.StickerSheetStart
import app.logdate.ui.navigation.ViewModelsPerVisit
import app.logdate.ui.navigation.taggedEntry
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

/**
 * Makes a postcard from the picture at [photoUri] and mails it.
 *
 * @property day The day the picture is from, whose other pictures are offered too.
 * @property isFinished Whether the picture is a whole card front already, such as one made in the canvas editor.
 * @property card A card sent before, to send again.
 * @property to Who that card went to.
 */
@Serializable
data class PostcardMailRoute(
    val photoUri: String,
    val day: LocalDate? = null,
    val isFinished: Boolean = false,
    val card: PostcardDraft? = null,
    val to: MailingAddress? = null,
) : NavKey

/**
 * Fills sticker sheets and orders them.
 *
 * @property stickerId A sticker to start with.
 * @property sheet A sheet ordered before, to order again.
 * @property to Who that sheet went to.
 */
@Serializable
data class StickerSheetRoute(
    val stickerId: String? = null,
    val sheet: StickerSheetDraft? = null,
    val to: MailingAddress? = null,
) : NavKey

/**
 * Makes a book and orders it.
 *
 * @property source What it is made from first, as [journalSourceId] names it. The latest year when null.
 * @property book A book ordered before, to order again.
 * @property to Who that book went to.
 */
@Serializable
data class BookRoute(
    val source: String? = null,
    val book: BookDraft? = null,
    val to: MailingAddress? = null,
) : NavKey

/** Everything that was printed and mailed. */
@Serializable
data object PrintOrdersRoute : NavKey

/**
 * Registers the screens for printing and for what was ordered.
 *
 * @param onOrderAgain opens the route that makes the same thing again
 * @param onNewBook starts a book
 * @param onNewSheet starts a sticker sheet, or null where stickers can't be made
 * @param onNewSticker opens the sticker maker, or null where stickers can't be made
 */
fun EntryProviderScope<NavKey>.printEntries(
    onBack: () -> Unit,
    onOrderAgain: (NavKey) -> Unit,
    onNewBook: () -> Unit,
    onNewSheet: (() -> Unit)? = null,
    onNewSticker: (() -> Unit)? = null,
) {
    taggedEntry<PostcardMailRoute>(metadata = ViewModelsPerVisit) { route ->
        PostcardMailScreen(PostcardStart(route.photoUri, route.day, route.isFinished, route.card, route.to), onClose = onBack)
    }
    taggedEntry<StickerSheetRoute>(metadata = ViewModelsPerVisit) { route ->
        StickerSheetScreen(
            StickerSheetStart(route.stickerId?.let(Uuid::parse), route.sheet, route.to),
            onClose = onBack,
            onNewSticker = onNewSticker,
        )
    }
    taggedEntry<BookRoute>(metadata = ViewModelsPerVisit) { route ->
        BookScreen(BookStart(route.source, route.book, route.to), onClose = onBack)
    }
    taggedEntry<PrintOrdersRoute>(metadata = ViewModelsPerVisit) {
        OrdersScreen(
            onClose = onBack,
            onNewBook = onNewBook,
            onNewSheet = onNewSheet,
            onOrderAgain = { order -> onOrderAgain(order.againRoute()) },
        )
    }
}

/** Where the same thing is made again, for the same person. */
private fun PrintOrder.againRoute(): NavKey =
    when (val item = item) {
        is PrintedItem.Postcard -> PostcardMailRoute(item.card.photoUri, card = item.card, to = recipient)
        is PrintedItem.Stickers -> StickerSheetRoute(sheet = item.sheet, to = recipient)
        is PrintedItem.Book -> BookRoute(book = item.book, to = recipient)
    }
