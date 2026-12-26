package app.logdate.feature.postcards.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.postcards.ui.CanvasEditorScreen
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import app.logdate.feature.postcards.ui.PostcardViewerScreen
import app.logdate.ui.navigation.ViewModelsPerVisit
import app.logdate.ui.navigation.taggedEntry
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

/**
 * Open the canvas editor for the postcard or carousel [postcardId].
 *
 * A new one gets its id here and begins with [start], so going back to a new canvas after Android stopped the
 * app finds the saved work instead of a second copy.
 */
@Serializable
data class PostcardEditorRoute(
    val postcardId: String = Uuid.random().toString(),
    val start: CanvasStart = CanvasStart.Blank,
) : NavKey {
    constructor(postcardId: Uuid) : this(postcardId.toString())
}

@Serializable
data class PostcardViewerRoute(
    val postcardId: String,
) : NavKey {
    constructor(postcardId: Uuid) : this(postcardId.toString())
}

/** Registers the canvas editor entry. Each visit reads the saved canvas, so it has what changed since the last one. */
fun EntryProviderScope<NavKey>.postcardEditorEntry(
    onClose: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onPrint: ((String) -> Unit)? = null,
) {
    taggedEntry<PostcardEditorRoute>(metadata = ViewModelsPerVisit) { route ->
        CanvasEditorScreen(
            target = PostcardEditorTarget(postcardId = Uuid.parse(route.postcardId), start = route.start),
            onClose = onClose,
            onOpenDay = onOpenDay,
            onPrint = onPrint,
        )
    }
}

/** Registers the Postcard viewer entry. */
fun EntryProviderScope<NavKey>.postcardViewerEntry(
    onNavigateBack: () -> Unit,
    onEditPostcard: (Uuid) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onPrint: ((String) -> Unit)? = null,
) {
    taggedEntry<PostcardViewerRoute>(metadata = ViewModelsPerVisit) { route ->
        PostcardViewerScreen(
            postcardId = Uuid.parse(route.postcardId),
            onNavigateBack = onNavigateBack,
            onEditPostcard = onEditPostcard,
            onOpenDay = onOpenDay,
            onPrint = onPrint,
        )
    }
}

/**
 * Registers the canvas editor and the viewer.
 *
 * @param onPrint prints and mails a finished postcard, from the image it was made into. Null while that isn't offered.
 */
fun EntryProviderScope<NavKey>.postcardsEntries(
    onEditPostcard: (Uuid) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onPrint: ((String) -> Unit)? = null,
) {
    postcardEditorEntry(onClose = onNavigateBack, onOpenDay = onOpenDay, onPrint = onPrint)
    postcardViewerEntry(onNavigateBack = onNavigateBack, onEditPostcard = onEditPostcard, onOpenDay = onOpenDay, onPrint = onPrint)
}
