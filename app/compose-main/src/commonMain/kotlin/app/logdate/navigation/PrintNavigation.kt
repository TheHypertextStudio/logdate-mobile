package app.logdate.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.feature.print.book.journalSourceId
import app.logdate.feature.print.navigation.BookRoute
import app.logdate.feature.print.navigation.PostcardMailRoute
import app.logdate.feature.print.navigation.PrintOrdersRoute
import app.logdate.feature.print.navigation.StickerSheetRoute
import app.logdate.feature.stickers.navigation.StickerMakerRoute
import kotlinx.datetime.LocalDate
import kotlin.uuid.Uuid

/** The ways other screens reach printing. */
internal class PrintNavigation(
    private val backStack: NavBackStack<NavKey>,
) {
    fun openOrders() {
        backStack.add(PrintOrdersRoute)
    }

    /** Starts a postcard from a photo, taken on [day]. */
    fun mailPhoto(
        uri: String,
        day: LocalDate?,
    ) {
        backStack.add(PostcardMailRoute(uri, day))
    }

    /** Starts a postcard whose front was already made in the canvas editor. */
    fun mailFinished(uri: String) {
        backStack.add(PostcardMailRoute(uri, isFinished = true))
    }

    fun startBook() {
        backStack.add(BookRoute())
    }

    /** Starts a book from what is in a journal. */
    fun printJournal(journalId: Uuid) {
        backStack.add(BookRoute(source = journalSourceId(journalId)))
    }

    fun startSheet() {
        backStack.add(StickerSheetRoute())
    }

    /** Opens the sticker maker on top of a sheet, which picks up what is made there. */
    fun makeStickerForSheet() {
        backStack.add(StickerMakerRoute())
    }

    /**
     * Puts the sticker that was just made on a sheet. Goes back to the sheet the maker was opened from, or
     * starts one in its place.
     */
    fun printSticker(stickerId: Uuid) {
        backStack.removeLastOrNull()
        if (backStack.lastOrNull() !is StickerSheetRoute) backStack.add(StickerSheetRoute(stickerId.toString()))
    }
}

/** Null while [FeatureFlag.PRINTING] is off, so no screen offers a way in. */
@Composable
internal fun rememberPrintNavigation(
    flags: FeatureFlagStore,
    backStack: NavBackStack<NavKey>,
): PrintNavigation? {
    val isEnabled by remember(flags) { flags.observe(FeatureFlag.PRINTING) }
        .collectAsState(initial = FeatureFlag.PRINTING.defaultEnabled)
    return remember(isEnabled, backStack) { PrintNavigation(backStack).takeIf { isEnabled } }
}
