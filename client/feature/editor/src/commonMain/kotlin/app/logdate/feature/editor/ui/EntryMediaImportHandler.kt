@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.logdate.feature.editor.ui.drop.EntryMediaImport
import app.logdate.feature.editor.ui.drop.MediaImportProblem
import app.logdate.feature.editor.ui.editor.EntryEditorViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.media_import_unreadable
import logdate.client.feature.editor.generated.resources.media_import_unsupported
import org.jetbrains.compose.resources.getString

internal fun entryMediaImportHandler(
    viewModel: EntryEditorViewModel,
    snackbar: SnackbarHostState,
    scope: CoroutineScope,
): (EntryMediaImport) -> Unit =
    { result ->
        viewModel.setInitialAttachments(result.uris)
        result.problems.firstOrNull()?.let { problem ->
            scope.launch { snackbar.showSnackbar(problem.message()) }
        }
    }

/** What to tell the person about files left out of an entry. */
suspend fun MediaImportProblem.message(): String =
    getString(
        when (this) {
            MediaImportProblem.Unsupported -> Res.string.media_import_unsupported
            MediaImportProblem.Unreadable -> Res.string.media_import_unreadable
        },
    )

/** Says once why files are missing from an entry that was started by dropping them. */
@Composable
internal fun AttachmentProblemEffect(
    problem: MediaImportProblem?,
    snackbar: SnackbarHostState,
) {
    var isTold by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(problem) {
        if (problem == null || isTold) return@LaunchedEffect
        isTold = true
        snackbar.showSnackbar(problem.message())
    }
}
