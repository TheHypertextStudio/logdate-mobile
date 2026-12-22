package app.logdate.feature.library.navigation

import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.library.ui.LibraryScreen
import app.logdate.feature.library.ui.detail.MediaDetailScreen
import app.logdate.ui.common.transitions.TransitionKeys
import app.logdate.ui.common.transitions.openedPageBounds
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.asMetadata
import app.logdate.ui.navigation.taggedEntry
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data object LibraryOverviewRoute : NavKey

@Serializable
data class MediaDetailRoute(
    val id: String,
) : NavKey {
    constructor(id: Uuid) : this(id.toString())
}

/** Registers the Library overview entry. */
fun EntryProviderScope<NavKey>.libraryOverviewEntry(
    onOpenMediaDetail: (Uuid) -> Unit,
    onWriteAbout: (List<String>) -> Unit,
    onCreateJournal: () -> Unit,
    onOpenPostcards: (() -> Unit)? = null,
    onMakePostcard: ((List<Uuid>) -> Unit)? = null,
    onMakeCarousel: ((List<Uuid>) -> Unit)? = null,
) {
    taggedEntry<LibraryOverviewRoute>(metadata = ActivityPresentation.Collection("library").asMetadata()) {
        LibraryScreen(
            onOpenMediaDetail = onOpenMediaDetail,
            onWriteAbout = onWriteAbout,
            onCreateJournal = onCreateJournal,
            onOpenPostcards = onOpenPostcards,
            onMakePostcard = onMakePostcard,
            onMakeCarousel = onMakeCarousel,
        )
    }
}

/** Registers the Media detail entry. */
fun EntryProviderScope<NavKey>.mediaDetailEntry(onBack: () -> Unit) {
    taggedEntry<MediaDetailRoute>(metadata = ActivityPresentation.Detail("library").asMetadata()) { route ->
        val mediaId = Uuid.parse(route.id)
        MediaDetailScreen(
            mediaId = mediaId,
            onBack = onBack,
            modifier = Modifier.openedPageBounds(TransitionKeys.libraryMediaTransition(mediaId)),
        )
    }
}

/** Convenience to register both Library entries at once. */
fun EntryProviderScope<NavKey>.libraryEntries(
    onOpenMediaDetail: (Uuid) -> Unit,
    onWriteAbout: (List<String>) -> Unit,
    onCreateJournal: () -> Unit,
    onBack: () -> Unit,
    onOpenPostcards: (() -> Unit)? = null,
    onMakePostcard: ((List<Uuid>) -> Unit)? = null,
    onMakeCarousel: ((List<Uuid>) -> Unit)? = null,
) {
    libraryOverviewEntry(onOpenMediaDetail, onWriteAbout, onCreateJournal, onOpenPostcards, onMakePostcard, onMakeCarousel)
    mediaDetailEntry(onBack = onBack)
}
