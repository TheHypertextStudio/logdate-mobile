package app.logdate.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.feature.editor.navigation.EntryEditorRoute
import app.logdate.feature.editor.ui.drop.NewEntryDropViewModel
import app.logdate.feature.editor.ui.drop.acceptsDroppedMimeType
import app.logdate.feature.editor.ui.message
import app.logdate.ui.workspace.WorkspaceCreateDrop
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

/**
 * Opens a new entry with whatever is dropped on New entry. When none of it can go in an entry,
 * [messages] says why and no entry opens.
 */
@Composable
internal fun rememberNewEntryDrop(
    messages: SnackbarHostState,
    viewModel: NewEntryDropViewModel = koinViewModel(),
    onOpen: (EntryEditorRoute) -> Unit,
): WorkspaceCreateDrop {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val currentOnOpen by rememberUpdatedState(onOpen)
    LaunchedEffect(state.ready) {
        val drop = state.ready ?: return@LaunchedEffect
        viewModel.onOpened()
        if (drop.hasContent) {
            currentOnOpen(EntryEditorRoute(attachments = drop.attachments, initialText = drop.text, attachmentProblem = drop.problem))
        } else {
            drop.problem?.let { problem -> scope.launch { messages.showSnackbar(problem.message()) } }
        }
    }
    return WorkspaceCreateDrop(
        accepts = { drag -> drag.hasFiles || drag.mimeTypes.any(::acceptsDroppedMimeType) },
        onDrop = viewModel::take,
        isPreparing = state.isPreparing,
    )
}
