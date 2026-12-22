package app.logdate.feature.print.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintedItem
import app.logdate.feature.print.ui.OrdersScreen
import app.logdate.feature.print.ui.PostcardMailScreen
import app.logdate.feature.print.ui.PostcardStart
import app.logdate.ui.navigation.ViewModelsPerVisit
import app.logdate.ui.navigation.taggedEntry
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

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

/** Everything that was printed and mailed. */
@Serializable
data object PrintOrdersRoute : NavKey

/** Registers the screens for printing and for what was ordered. */
fun EntryProviderScope<NavKey>.printEntries(
    onBack: () -> Unit,
    onOrderAgain: (NavKey) -> Unit,
) {
    taggedEntry<PostcardMailRoute>(metadata = ViewModelsPerVisit) { route ->
        PostcardMailScreen(PostcardStart(route.photoUri, route.day, route.isFinished, route.card, route.to), onClose = onBack)
    }
    taggedEntry<PrintOrdersRoute>(metadata = ViewModelsPerVisit) {
        OrdersScreen(
            onClose = onBack,
            onOrderAgain = { order -> onOrderAgain(order.againRoute()) },
        )
    }
}

/** Where the same thing is made again, for the same person. */
private fun PrintOrder.againRoute(): NavKey =
    when (val item = item) {
        is PrintedItem.Postcard -> PostcardMailRoute(item.card.photoUri, card = item.card, to = recipient)
    }
