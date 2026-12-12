@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.location.timeline.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.client.text.asString
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.WorkspaceSurface
import app.logdate.ui.theme.workspaceContainer
import app.logdate.ui.theme.workspaceContent
import logdate.client.feature.location.timeline.generated.resources.Res
import logdate.client.feature.location.timeline.generated.resources.history_add_memory
import logdate.client.feature.location.timeline.generated.resources.history_add_visit
import logdate.client.feature.location.timeline.generated.resources.history_cancel
import logdate.client.feature.location.timeline.generated.resources.history_change_activity
import logdate.client.feature.location.timeline.generated.resources.history_change_place
import logdate.client.feature.location.timeline.generated.resources.history_change_time
import logdate.client.feature.location.timeline.generated.resources.history_close
import logdate.client.feature.location.timeline.generated.resources.history_confirm_delete
import logdate.client.feature.location.timeline.generated.resources.history_delete
import logdate.client.feature.location.timeline.generated.resources.history_delete_body
import logdate.client.feature.location.timeline.generated.resources.history_delete_title
import logdate.client.feature.location.timeline.generated.resources.history_link_memory
import logdate.client.feature.location.timeline.generated.resources.history_visit_settings
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun HistoryDetail(
    item: HistoryItemUi,
    actions: HumanLocationHistoryActions,
    showCloseAction: Boolean = false,
) {
    var confirmDelete by remember(item.id) { mutableStateOf(false) }
    HumanLocationHistoryDetailContent(
        item,
        actions,
        onRequestDelete = { confirmDelete = true },
        showCloseAction = showCloseAction,
    )
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(Res.string.history_delete_title)) },
            text = { Text(stringResource(Res.string.history_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    actions.onEdit(item.id, HistoryEditAction.Delete)
                }) { Text(stringResource(Res.string.history_confirm_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(Res.string.history_cancel)) }
            },
        )
    }
}

@Composable
fun HumanLocationHistoryDetailContent(
    item: HistoryItemUi,
    actions: HumanLocationHistoryActions,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier,
    showCloseAction: Boolean = false,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = Spacing.lg, end = Spacing.lg, top = 10.dp, bottom = Spacing.lg),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg),
    ) {
        HistoryDetailHeader(item, actions.onCloseDetail, showCloseAction = showCloseAction)
        val confirmPlace =
            actions.onConfirmPlace
                ?.takeIf { !item.isApproximate && item.disambiguationCandidates.isNotEmpty() }
                ?.let { onConfirmPlace -> Triple(item.id, item.disambiguationCandidates, onConfirmPlace) }
        Presence(value = confirmPlace) { (itemId, candidates, onConfirmPlace) ->
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                candidates.forEach { chip ->
                    SuggestionChip(
                        onClick = { onConfirmPlace(itemId, chip.place) },
                        icon = if (chip.isConfirmation) ({ Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }) else null,
                        label = { Text(chip.label.asString(), style = MaterialTheme.typography.labelMedium) },
                    )
                }
            }
        }
        Presence(value = item.takeIf { it.memories.isNotEmpty() || it.kind == HistoryItemKind.Visit }) { shown ->
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                HistoryMemoriesShowcase(
                    memories = shown.memories,
                    onOpenMemory = actions.onOpenMemory,
                    emphasized = true,
                )
                Presence(visible = shown.kind == HistoryItemKind.Visit) {
                    FilledTonalButton(
                        onClick = { actions.onEdit(shown.id, HistoryEditAction.AddMemory) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Add, null, Modifier.size(20.dp))
                        Text(stringResource(Res.string.history_add_memory), Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                stringResource(Res.string.history_visit_settings),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.xs).semantics { heading() },
            )
            HistoryDetailActions(item, actions)
            Presence(visible = item.kind == HistoryItemKind.Visit) {
                HistoryDeleteAction(onRequestDelete)
            }
        }
    }
}

@Composable
private fun HistoryDetailHeader(
    item: HistoryItemUi,
    onCloseDetail: () -> Unit,
    showCloseAction: Boolean,
) {
    val badgeIcon =
        when (item.kind) {
            HistoryItemKind.Visit -> categoryIcon(item.placeCategory)
            HistoryItemKind.Journey -> travelModeIcon(item.travelMode)
            HistoryItemKind.Gap -> Icons.Default.MoreHoriz
        }
    val supporting = item.supportingText?.asString().orEmpty()
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                item.title.asString(),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Presence(visible = showCloseAction, axis = PresenceAxis.Horizontal) {
                IconButton(onClick = onCloseDetail) {
                    Icon(Icons.Default.Close, stringResource(Res.string.history_close))
                }
            }
        }
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(
                    Icons.Default.Schedule,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    item.timeLabel.asString(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Presence(value = supporting.takeIf { it.isNotBlank() }) { supportingText ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Icon(
                        badgeIcon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        supportingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryDetailActions(
    item: HistoryItemUi,
    actions: HumanLocationHistoryActions,
) {
    val edits =
        when (item.kind) {
            HistoryItemKind.Visit -> {
                listOf(
                    HistoryEditAction.ChangePlace,
                    HistoryEditAction.ChangeTime,
                    HistoryEditAction.LinkMemory,
                )
            }

            HistoryItemKind.Journey -> {
                listOf(HistoryEditAction.ChangeActivity, HistoryEditAction.ChangeTime)
            }

            HistoryItemKind.Gap -> {
                listOf(HistoryEditAction.AddVisit)
            }
        }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        edits.forEachIndexed { index, action ->
            Surface(
                onClick = { actions.onEdit(item.id, action) },
                shape = segmentedActionShape(index, edits.size),
                color = MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Group),
                contentColor = MaterialTheme.colorScheme.workspaceContent(WorkspaceSurface.Group),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        when (action) {
                            HistoryEditAction.ChangePlace -> Icons.Default.EditLocationAlt
                            HistoryEditAction.ChangeTime -> Icons.Default.Schedule
                            HistoryEditAction.LinkMemory -> Icons.Default.Link
                            HistoryEditAction.ChangeActivity -> Icons.Default.Route
                            else -> Icons.Default.Add
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(action.label()),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryDeleteAction(onRequestDelete: () -> Unit) {
    Surface(
        onClick = onRequestDelete,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Group),
        contentColor = MaterialTheme.colorScheme.error,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.error,
            )
            Text(
                stringResource(Res.string.history_delete),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun segmentedActionShape(
    index: Int,
    count: Int,
): RoundedCornerShape =
    when {
        count <= 1 -> RoundedCornerShape(16.dp)
        index == 0 -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
        index == count - 1 -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
        else -> RoundedCornerShape(4.dp)
    }

private fun HistoryEditAction.label() =
    when (this) {
        HistoryEditAction.ChangePlace -> Res.string.history_change_place
        HistoryEditAction.ChangeActivity -> Res.string.history_change_activity
        HistoryEditAction.ChangeTime -> Res.string.history_change_time
        HistoryEditAction.AddVisit -> Res.string.history_add_visit
        HistoryEditAction.AddMemory -> Res.string.history_add_memory
        HistoryEditAction.LinkMemory -> Res.string.history_link_memory
        HistoryEditAction.Delete -> Res.string.history_delete
    }
