@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.logdate.ui.motion.Presence
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.WorkspaceSurface
import app.logdate.ui.theme.workspaceContainer
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.selection_clear
import logdate.client.ui.generated.resources.selection_count
import org.jetbrains.compose.resources.stringResource

/** One thing to do with everything selected. [label] is one to three words. */
data class SelectionAction(
    val label: String,
    val icon: Painter,
    val onClick: () -> Unit,
)

/**
 * The floating bar for the items selected in a list or grid, the same on every device.
 *
 * It says how many items are selected, clears the selection, and lists [actions] in order. It floats
 * over the content, so selecting never moves what is under the finger. When every action fits beside
 * the count the bar is one row; otherwise the actions take a second row with their labels under the
 * icons.
 *
 * @param progress What is happening to the selection, such as "Saving 2 photos". Replaces the count
 *   and turns the actions off until it is null again.
 * @param problem Why the last action did not finish and what to do about it.
 */
@Composable
fun SelectionBar(
    count: Int,
    actions: List<SelectionAction>,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    progress: String? = null,
    problem: String? = null,
) {
    BoxWithConstraints(modifier.padding(Spacing.md), contentAlignment = Alignment.BottomCenter) {
        val textScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val oneRowWidth = SUMMARY_WIDTH * textScale + ACTION_WIDTH * textScale * actions.size
        val oneRow = maxWidth >= oneRowWidth
        Surface(
            modifier = Modifier.widthIn(max = oneRowWidth).testTag(SELECTION_BAR_TAG),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Raised),
            shadowElevation = 3.dp,
        ) {
            Column(Modifier.padding(Spacing.sm)) {
                Presence(value = problem) { shown ->
                    Text(
                        text = shown,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier =
                            Modifier
                                .padding(horizontal = Spacing.md, vertical = Spacing.sm)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                // The count takes a whole row when the actions do not fit beside it.
                FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
                    SelectionSummary(
                        text = progress ?: stringResource(Res.string.selection_count, count),
                        onClear = onClear,
                        modifier = if (oneRow) Modifier.weight(1f) else Modifier.fillMaxWidth(),
                    )
                    actions.forEach { action ->
                        SelectionActionButton(
                            action = action,
                            enabled = progress == null,
                            stacked = !oneRow,
                            modifier = if (oneRow) Modifier else Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionSummary(
    text: String,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClear, shapes = IconButtonDefaults.shapes()) {
            Icon(PlatformIcons.close(), stringResource(Res.string.selection_clear))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            modifier =
                Modifier
                    .weight(1f)
                    .padding(horizontal = Spacing.xs)
                    .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** An action with its label beside the icon, or under it when [stacked]. */
@Composable
private fun SelectionActionButton(
    action: SelectionAction,
    enabled: Boolean,
    stacked: Boolean,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = action.onClick,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(horizontal = if (stacked) Spacing.xs else Spacing.md, vertical = Spacing.sm),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically,
            maxItemsInEachRow = if (stacked) 1 else Int.MAX_VALUE,
        ) {
            Icon(action.icon, contentDescription = null, modifier = Modifier.size(ACTION_ICON_SIZE))
            Text(
                text = action.label,
                style = if (stacked) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Test tag on the selection bar. */
const val SELECTION_BAR_TAG = "selection_bar"

private val SUMMARY_WIDTH = 180.dp
private val ACTION_WIDTH = 132.dp
private val ACTION_ICON_SIZE = 20.dp
