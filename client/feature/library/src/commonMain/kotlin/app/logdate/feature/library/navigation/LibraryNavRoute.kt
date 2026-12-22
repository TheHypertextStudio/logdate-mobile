package app.logdate.feature.library.navigation

import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.library.ui.LibraryScreen
import app.logdate.feature.library.ui.detail.MediaDetailScreen
import app.logdate.ui.common.transitions.TransitionKeys
import app.logdate.ui.common.transitions.openedPageBounds
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.ViewModelsPerVisit
import app.logdate.ui.navigation.asMetadata
import app.logdate.ui.navigation.taggedEntry
import app.logdate.ui.workspace.LocalWorkspacePane
import app.logdate.ui.workspace.WorkspacePane
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data object LibraryOverviewRoute : NavKey

/**
 * An open photo, video or recording.
 *
 * @property id what was opened. The person may since have moved to another item.
 * @property fromLibrary whether it follows what is chosen in the Library's grid, and the grid marks it.
 */
@Serializable
data class MediaDetailRoute(
    val id: String,
    val fromLibrary: Boolean = false,
) : NavKey {
    constructor(id: Uuid) : this(id.toString())
}

/**
 * Registers the Library overview entry.
 *
 * @param openItem the item that is open, which the grid marks when it is beside it.
 * @param onMakeSticker adds Make a sticker to photos' right-click menu. Null hides it.
 */
fun EntryProviderScope<NavKey>.libraryOverviewEntry(
    onOpenMediaDetail: (Uuid) -> Unit,
    onWriteAbout: (List<String>) -> Unit,
    onCreateJournal: () -> Unit,
    onOpenCanvas: (Uuid) -> Unit = {},
    onNewPostcard: (() -> Unit)? = null,
    onMakePostcard: ((List<Uuid>) -> Unit)? = null,
    onMakeCarousel: ((List<Uuid>) -> Unit)? = null,
    openItem: Uuid? = null,
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    taggedEntry<LibraryOverviewRoute>(metadata = ActivityPresentation.Collection("library").asMetadata()) {
        LibraryScreen(
            onOpenMediaDetail = onOpenMediaDetail,
            onWriteAbout = onWriteAbout,
            onCreateJournal = onCreateJournal,
            onOpenCanvas = onOpenCanvas,
            onNewPostcard = onNewPostcard,
            onMakePostcard = onMakePostcard,
            onMakeCarousel = onMakeCarousel,
            openItem = openItem,
            onMakeSticker = onMakeSticker,
        )
    }
}

/**
 * Registers the Media detail entry. Each opened item loads afresh, so none shows what was open before.
 *
 * @param openItem the item chosen in the Library's grid.
 * @param onShown called as the open item changes, such as after a swipe.
 * @param onOpenFullScreen gives an item open beside the grid the whole screen.
 * @param onPrintPhoto starts a printed postcard from a photo. Null while printing isn't offered.
 * @param onMakeSticker adds Make a sticker to photos. Null hides it.
 */
fun EntryProviderScope<NavKey>.mediaDetailEntry(
    onBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenJournal: (Uuid) -> Unit,
    openItem: Uuid? = null,
    onShown: (Uuid) -> Unit = {},
    onOpenFullScreen: ((Uuid) -> Unit)? = null,
    onPrintPhoto: ((String, LocalDate?) -> Unit)? = null,
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    taggedEntry<MediaDetailRoute>(
        metadata = ActivityPresentation.Detail("library", fillsScreen = true).asMetadata() + ViewModelsPerVisit,
    ) { route ->
        val mediaId = Uuid.parse(route.id)
        val besideGrid = LocalWorkspacePane.current == WorkspacePane.Detail
        MediaDetailScreen(
            mediaId = mediaId,
            onBack = onBack,
            onNavigateToJournal = onOpenJournal,
            onOpenDay = onOpenDay,
            // Beside the grid the item never leaves its place there, so it has nothing to grow from.
            modifier = if (besideGrid) Modifier else Modifier.openedPageBounds(TransitionKeys.libraryMediaTransition(mediaId)),
            besideGrid = besideGrid,
            followsGrid = route.fromLibrary,
            selectedId = openItem.takeIf { route.fromLibrary },
            onShown = if (route.fromLibrary) onShown else { _ -> },
            onFullScreen = onOpenFullScreen.takeIf { besideGrid },
            onPrintPhoto = onPrintPhoto,
            onMakeSticker = onMakeSticker,
        )
    }
}

/** Convenience to register both Library entries at once. */
fun EntryProviderScope<NavKey>.libraryEntries(
    openItem: Uuid?,
    onOpenMediaDetail: (Uuid) -> Unit,
    onMediaShown: (Uuid) -> Unit,
    onOpenFullScreen: (Uuid) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenJournal: (Uuid) -> Unit,
    onWriteAbout: (List<String>) -> Unit,
    onCreateJournal: () -> Unit,
    onBack: () -> Unit,
    onOpenCanvas: (Uuid) -> Unit = {},
    onNewPostcard: (() -> Unit)? = null,
    onMakePostcard: ((List<Uuid>) -> Unit)? = null,
    onMakeCarousel: ((List<Uuid>) -> Unit)? = null,
    onPrintPhoto: ((String, LocalDate?) -> Unit)? = null,
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    libraryOverviewEntry(
        onOpenMediaDetail = onOpenMediaDetail,
        onWriteAbout = onWriteAbout,
        onCreateJournal = onCreateJournal,
        onOpenCanvas = onOpenCanvas,
        onNewPostcard = onNewPostcard,
        onMakePostcard = onMakePostcard,
        onMakeCarousel = onMakeCarousel,
        openItem = openItem,
        onMakeSticker = onMakeSticker,
    )
    mediaDetailEntry(
        onBack = onBack,
        onOpenDay = onOpenDay,
        onOpenJournal = onOpenJournal,
        openItem = openItem,
        onShown = onMediaShown,
        onOpenFullScreen = onOpenFullScreen,
        onPrintPhoto = onPrintPhoto,
        onMakeSticker = onMakeSticker,
    )
}
