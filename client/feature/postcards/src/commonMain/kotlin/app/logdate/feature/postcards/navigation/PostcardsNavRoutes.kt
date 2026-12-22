package app.logdate.feature.postcards.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.postcards.ui.CanvasEditorScreen
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import app.logdate.feature.postcards.ui.PostcardViewerScreen
import app.logdate.feature.postcards.ui.PostcardsCollectionScreen
import app.logdate.ui.navigation.taggedEntry
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

/** Every postcard and carousel made so far. Opened from the Library. */
@Serializable
data object PostcardsCollectionRoute : NavKey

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

/** Registers the Postcards collection entry. */
fun EntryProviderScope<NavKey>.postcardsCollectionEntry(
    onBack: () -> Unit,
    onOpenPostcard: (Uuid) -> Unit,
    onCreateNew: () -> Unit,
) {
    taggedEntry<PostcardsCollectionRoute> {
        PostcardsCollectionScreen(
            onBack = onBack,
            onOpenPostcard = onOpenPostcard,
            onCreateNew = onCreateNew,
        )
    }
}

/** Registers the canvas editor entry. */
fun EntryProviderScope<NavKey>.postcardEditorEntry(
    onClose: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onPrint: ((String) -> Unit)? = null,
) {
    taggedEntry<PostcardEditorRoute> { route ->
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
    taggedEntry<PostcardViewerRoute> { route ->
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
 * Registers all three Postcards entries at once.
 *
 * @param onPrint prints and mails a finished postcard, from the image it was made into. Null while that isn't offered.
 */
fun EntryProviderScope<NavKey>.postcardsEntries(
    onOpenPostcard: (Uuid) -> Unit,
    onEditPostcard: (Uuid) -> Unit,
    onCreateNew: () -> Unit,
    onNavigateBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onPrint: ((String) -> Unit)? = null,
) {
    postcardsCollectionEntry(
        onBack = onNavigateBack,
        onOpenPostcard = onOpenPostcard,
        onCreateNew = onCreateNew,
    )
    postcardEditorEntry(onClose = onNavigateBack, onOpenDay = onOpenDay, onPrint = onPrint)
    postcardViewerEntry(onNavigateBack = onNavigateBack, onEditPostcard = onEditPostcard, onOpenDay = onOpenDay, onPrint = onPrint)
}
