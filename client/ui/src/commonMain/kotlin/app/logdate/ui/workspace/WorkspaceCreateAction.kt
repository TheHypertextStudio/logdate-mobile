@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.workspace

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.DragContents
import app.logdate.ui.common.DroppedItems
import app.logdate.ui.common.dropHighlight
import app.logdate.ui.common.dropTarget
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.creation.EntryCreationShape
import app.logdate.ui.creation.EntryCreationSource
import app.logdate.ui.creation.LocalEntryCreationLauncher
import app.logdate.ui.creation.entryCreationBounds
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformIcons

/**
 * Lets people start something new by dropping files or text on the create button.
 *
 * @property accepts whether a drag is welcome, asked when it starts.
 * @property onDrop takes what was dropped and answers whether any of it was used.
 * @property isPreparing whether files that were dropped are being copied, which the button shows.
 */
class WorkspaceCreateDrop(
    val accepts: (DragContents) -> Boolean,
    val onDrop: (DroppedItems) -> Boolean,
    val isPreparing: Boolean = false,
)

@Composable
internal fun WorkspaceCreateAction(
    onClick: () -> Unit,
    label: String,
    createEntryTransition: Boolean,
    source: EntryCreationSource,
    extended: Boolean? = null,
    active: Boolean = true,
    drop: WorkspaceCreateDrop? = null,
) {
    val launcher = LocalEntryCreationLauncher.current
    val sourceId = source.id
    val enabled = active && (!createEntryTransition || source.canLaunch)
    val shape = if (extended == null) EntryCreationShape.Round else EntryCreationShape.Large
    var dropIsOver by remember { mutableStateOf(false) }
    val dropModifier =
        Modifier
            .dropTarget(
                accepts = { active && drop?.accepts?.invoke(it) == true },
                onActiveChanged = { dropIsOver = it },
                onDrop = { drop?.onDrop?.invoke(it) == true },
            ).dropHighlight(dropIsOver, if (extended == null) CircleShape else MaterialTheme.shapes.large)
    val modifier =
        (if (createEntryTransition && active) Modifier.entryCreationBounds(sourceId, sourceShape = shape) else Modifier)
            .then(if (!enabled) Modifier.semantics { disabled() } else Modifier)
            .then(dropModifier)
    val click: () -> Unit = {
        io.github.aakira.napier.Napier
            .i("TAPTRACE click enabled=$enabled canLaunch=${source.canLaunch} id=$sourceId now=${source.id}")
        when {
            !enabled -> {}

            createEntryTransition -> {
                source.launch(sourceId, launcher, shape, onClick)
            }

            else -> {
                onClick()
            }
        }
    }
    @StaticBranch(StaticBranchReason.OptionalSlot)
    if (extended != null) {
        ExtendedFloatingActionButton(
            text = { Text(label, Modifier.clearAndSetSemantics {}) },
            icon = { CreateIcon(label, isPreparing = drop?.isPreparing == true) },
            onClick = click,
            expanded = extended,
            modifier = modifier,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    } else {
        FilledTonalIconButton(onClick = click, enabled = enabled, modifier = modifier) {
            CreateIcon(label, isPreparing = drop?.isPreparing == true)
        }
    }
}

/** The pen, or a spinner in its place while dropped files are copied. */
@Composable
private fun CreateIcon(
    label: String,
    isPreparing: Boolean,
) {
    ContentSwap(targetState = isPreparing, label = "CreateIcon") { preparing ->
        if (preparing) {
            CircularProgressIndicator(
                Modifier.size(24.dp).loadingDescription(),
                color = LocalContentColor.current,
                strokeWidth = 2.dp,
            )
        } else {
            Icon(PlatformIcons.newEntry(), label)
        }
    }
}
