package app.logdate.feature.stickers.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.stickers.maker.ui.StickerMakerScreen
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.ViewModelsPerVisit
import app.logdate.ui.navigation.asMetadata
import app.logdate.ui.navigation.taggedEntry
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class StickerMakerRoute(
    val sourceUri: String? = null, // null opens the start state, where Choose photo picks one
    val sourceNoteId: String? = null,
) : NavKey

/**
 * Registers the sticker maker. Each visit gets its own view model, so a new photo never reopens the
 * last session. Its `Detail` context is its own, so the related-content scene strategy never pairs
 * the maker with the screen that opened it. [onShare] adds Share to the saved state; null (until
 * sharing exists) hides it. [onPrint] adds Print there in the same way.
 */
fun EntryProviderScope<NavKey>.stickerMakerEntry(
    onClose: () -> Unit,
    onShare: ((stickerId: Uuid) -> Unit)? = null,
    onPrint: ((stickerId: Uuid) -> Unit)? = null,
) {
    taggedEntry<StickerMakerRoute>(metadata = ActivityPresentation.Detail("sticker-maker").asMetadata() + ViewModelsPerVisit) { route ->
        StickerMakerScreen(route = route, onClose = onClose, onShare = onShare, onPrint = onPrint)
    }
}
