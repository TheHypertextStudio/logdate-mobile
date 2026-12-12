package app.logdate.feature.editor.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import app.logdate.feature.editor.ui.NoteEditorScreen
import app.logdate.feature.editor.ui.editor.EntryEditorViewModel
import app.logdate.shared.model.location.VisitMemoryContext
import app.logdate.ui.LocalNavAnimatedVisibilityScope
import app.logdate.ui.LocalSharedTransitionScope
import app.logdate.ui.creation.EntryCreationShape
import app.logdate.ui.creation.LocalEntryCreationOpening
import app.logdate.ui.creation.LocalEntryCreationProgress
import app.logdate.ui.creation.entryCreationBounds
import app.logdate.ui.creation.rememberEntryCreationVisibilityProgress
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid
import app.logdate.feature.editor.ui.LocalAnimatedVisibilityScope as EditorLocalAnimatedVisibilityScope
import app.logdate.feature.editor.ui.LocalSharedTransitionScope as EditorLocalSharedTransitionScope

/**
 * What a new entry starts with. Any surface can host the new-entry flow with one of these:
 * the main app's editor route, onboarding's first entry, or a dedicated capture window.
 *
 * Strings rather than `Uuid`s so hosts can keep a request in saved navigation state.
 *
 * @property firstEntry The person's first entry, during onboarding. It opens ready to write, with
 *   every other way to start in the dock beneath, and resumes the newest saved draft if they left one.
 * @property launchMode What the entry opens ready to capture.
 * @property promptPhotoUri A photo to start the entry with.
 * @property initialText Text to start the entry with.
 * @property draftId An entry already in progress to continue, such as one moved into a floating window.
 */
@Serializable
data class NewEntryRequest(
    val journalIds: List<String> = emptyList(),
    val firstEntry: Boolean = false,
    val visitContext: VisitMemoryContext? = null,
    val launchMode: EditorLaunchMode = EditorLaunchMode.Default,
    val promptPhotoUri: String? = null,
    val initialText: String? = null,
    val markId: String? = null,
    val draftId: String? = null,
)

/**
 * The whole new-entry experience, with no knowledge of the surface around it.
 *
 * The host owns where the person goes next. [onBack] runs when they leave without saving: from
 * the close button, or from Back on an entry they have not started. [onSaved] runs once the entry
 * is saved. The flow takes its colors and type from the host's `MaterialTheme`, so a host can wrap
 * it in its own theme.
 *
 * Call it inside a `ViewModelStoreOwner` scoped to one visit, such as a navigation entry, so a new
 * visit starts a new entry.
 *
 * @param creationSourceId the create button the entry grows out of, marked on the host's side with
 *   `Modifier.entryCreationBounds`. Null opens it without that transform.
 * @param creationSourceShape that button's shape, which the entry starts from.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun NewEntryFlow(
    request: NewEntryRequest,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    creationSourceId: String? = null,
    creationSourceShape: EntryCreationShape = EntryCreationShape.Large,
    viewModel: EntryEditorViewModel = koinViewModel(),
) {
    val creationProgress = if (creationSourceId == null) 1f else rememberEntryCreationVisibilityProgress()
    val currentCreationProgress = rememberUpdatedState(creationProgress)
    val opening = remember { { currentCreationProgress.value < 1f } }
    CompositionLocalProvider(
        LocalEntryCreationProgress provides creationProgress,
        LocalEntryCreationOpening provides opening,
        EditorLocalSharedTransitionScope provides LocalSharedTransitionScope.current,
        EditorLocalAnimatedVisibilityScope provides LocalNavAnimatedVisibilityScope.current,
    ) {
        NewEntryScreen(
            request = request,
            onBack = onBack,
            onSaved = onSaved,
            viewModel = viewModel,
            modifier =
                modifier
                    .entryCreationBounds(creationSourceId, destination = true, sourceShape = creationSourceShape),
        )
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun NewEntryScreen(
    request: NewEntryRequest,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: EntryEditorViewModel,
    modifier: Modifier,
) {
    NoteEditorScreen(
        viewModel = viewModel,
        onNavigateBack = onBack,
        onEntrySaved = onSaved,
        firstEntry = request.firstEntry,
        journalIds = request.journalIds.map(Uuid::parse),
        visitContext = request.visitContext,
        launchMode = request.launchMode,
        promptPhotoUri = request.promptPhotoUri,
        initialTextContent = request.initialText,
        markId = request.markId?.let(Uuid::parse),
        draftId = request.draftId?.let(Uuid::parse),
        modifier = modifier,
    )
}

/** The new-entry part of an editor route, or null when the route reopens an entry or a draft. */
fun EntryEditorRoute.newEntryRequest(): NewEntryRequest? =
    if (entryId != null || draftId != null) {
        null
    } else {
        NewEntryRequest(
            journalIds = journalIds,
            firstEntry = firstEntry,
            visitContext = visitContext,
            launchMode = launchMode,
            promptPhotoUri = promptPhotoUri,
            initialText = initialText,
            markId = markId,
        )
    }
