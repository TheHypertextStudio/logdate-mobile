@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package app.logdate.feature.core.assistants

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.assistants.AssistantCapability
import app.logdate.ui.common.ExpandableToggleSettingsCard
import app.logdate.ui.common.LabeledCheckbox
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsSubsection
import app.logdate.ui.motion.Presence
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.assistant_capability_capture
import logdate.client.feature.core.generated.resources.assistant_capability_capture_description
import logdate.client.feature.core.generated.resources.assistant_capability_entries
import logdate.client.feature.core.generated.resources.assistant_capability_entries_description
import logdate.client.feature.core.generated.resources.assistant_capability_people
import logdate.client.feature.core.generated.resources.assistant_capability_people_description
import logdate.client.feature.core.generated.resources.assistant_capability_places
import logdate.client.feature.core.generated.resources.assistant_capability_places_description
import logdate.client.feature.core.generated.resources.assistant_connect_do
import logdate.client.feature.core.generated.resources.assistant_connect_journal_gone
import logdate.client.feature.core.generated.resources.assistant_connect_remove_journal
import logdate.client.feature.core.generated.resources.assistant_connect_see
import logdate.client.feature.core.generated.resources.assistant_journals_more
import logdate.client.feature.core.generated.resources.assistant_unfiled
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Journals named in a summary before the rest are counted. */
private const val NAMED_JOURNALS = 2

private val seeCapabilities = listOf(AssistantCapability.READ_MEMORIES, AssistantCapability.READ_PLACES, AssistantCapability.READ_PEOPLE)
private val doCapabilities = listOf(AssistantCapability.START_CAPTURE)

internal val AssistantCapability.icon: ImageVector
    get() =
        when (this) {
            AssistantCapability.READ_MEMORIES -> Icons.AutoMirrored.Rounded.MenuBook
            AssistantCapability.READ_PLACES -> Icons.Rounded.Place
            AssistantCapability.READ_PEOPLE -> Icons.Rounded.People
            AssistantCapability.START_CAPTURE -> Icons.Rounded.Mic
        }

private val AssistantCapability.title: StringResource
    get() =
        when (this) {
            AssistantCapability.READ_MEMORIES -> Res.string.assistant_capability_entries
            AssistantCapability.READ_PLACES -> Res.string.assistant_capability_places
            AssistantCapability.READ_PEOPLE -> Res.string.assistant_capability_people
            AssistantCapability.START_CAPTURE -> Res.string.assistant_capability_capture
        }

private val AssistantCapability.description: StringResource
    get() =
        when (this) {
            AssistantCapability.READ_MEMORIES -> Res.string.assistant_capability_entries_description
            AssistantCapability.READ_PLACES -> Res.string.assistant_capability_places_description
            AssistantCapability.READ_PEOPLE -> Res.string.assistant_capability_people_description
            AssistantCapability.START_CAPTURE -> Res.string.assistant_capability_capture_description
        }

/** Modal page shell for the assistant connect prompt with a close button and pinned action bar. */
@Composable
internal fun AssistantPage(
    navigationIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    bottomBar: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = navigationIcon,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = bottomBar,
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = SettingsDefaults.SingleColumnMaxWidth).fillMaxWidth(),
                contentPadding =
                    PaddingValues(
                        start = SettingsDefaults.ContentHorizontalPadding,
                        end = SettingsDefaults.ContentHorizontalPadding,
                        bottom = SettingsDefaults.SectionSpacing,
                    ),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                content = content,
            )
        }
    }
}

/**
 * The "See" and "Do" switches for the capabilities an assistant asked for. Entries expand into a journal
 * picker so the person can narrow what is shared without leaving the page.
 */
internal fun LazyListScope.assistantAccessTiles(
    offered: Set<AssistantCapability>,
    journals: List<AssistantJournalOption>,
    selection: AssistantAccessSelection,
    enabled: Boolean,
    onSelectionChange: (AssistantAccessSelection) -> Unit,
    showGroupLabels: Boolean = true,
    itemHorizontalPadding: Dp = 0.dp,
) {
    val availableIds = journals.map { it.id }.toSet()
    val groups = listOf(Res.string.assistant_connect_see to seeCapabilities, Res.string.assistant_connect_do to doCapabilities)
    groups.forEach { (label, group) ->
        val shown = group.filter { it in offered }
        if (shown.isEmpty()) return@forEach
        if (showGroupLabels) {
            item(key = label.key) {
                SettingsSubsection(
                    title = stringResource(label),
                    modifier = Modifier.padding(horizontal = itemHorizontalPadding),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        shown.forEach { capability ->
                            AssistantCapabilityCard(capability, journals, availableIds, selection, enabled, onSelectionChange)
                        }
                    }
                }
            }
        } else {
            shown.forEach { capability ->
                item(key = capability.name) {
                    AssistantCapabilityCard(
                        capability = capability,
                        journals = journals,
                        availableIds = availableIds,
                        selection = selection,
                        enabled = enabled,
                        onSelectionChange = onSelectionChange,
                        modifier = Modifier.padding(horizontal = itemHorizontalPadding),
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantCapabilityCard(
    capability: AssistantCapability,
    journals: List<AssistantJournalOption>,
    availableIds: Set<kotlin.uuid.Uuid>,
    selection: AssistantAccessSelection,
    enabled: Boolean,
    onSelectionChange: (AssistantAccessSelection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val checked = capability in selection.capabilities
    val extra: (@Composable () -> Unit)? =
        if (capability == AssistantCapability.READ_MEMORIES) {
            { AssistantJournalPicker(journals, selection, enabled, onSelectionChange) }
        } else {
            null
        }
    ExpandableToggleSettingsCard(
        icon = capability.icon,
        title = stringResource(capability.title),
        subtitle =
            if (capability == AssistantCapability.READ_MEMORIES && checked) {
                entriesSummary(journals, selection)
            } else {
                stringResource(capability.description)
            },
        checked = checked,
        enabled = enabled,
        onCheckedChange = { onSelectionChange(selection.withCapability(capability, it, availableIds)) },
        modifier = modifier,
        extra = extra,
    )
}

@Composable
private fun entriesSummary(
    journals: List<AssistantJournalOption>,
    selection: AssistantAccessSelection,
): String {
    val names =
        journals.filter { it.id in selection.journalIds }.map { it.title } +
            listOfNotNull(stringResource(Res.string.assistant_unfiled).takeIf { selection.includeUnfiled })
    if (names.size <= NAMED_JOURNALS + 1) return names.joinToString(", ")
    return stringResource(Res.string.assistant_journals_more, names.take(NAMED_JOURNALS).joinToString(", "), names.size - NAMED_JOURNALS)
}

@Composable
private fun AssistantJournalPicker(
    journals: List<AssistantJournalOption>,
    selection: AssistantAccessSelection,
    enabled: Boolean,
    onSelectionChange: (AssistantAccessSelection) -> Unit,
) {
    val availableIds = journals.map { it.id }.toSet()
    Column(Modifier.padding(top = Spacing.xs)) {
        journals.forEach { journal ->
            AssistantCheckRow(journal.title, journal.id in selection.journalIds, enabled) { checked ->
                val ids = if (checked) selection.journalIds + journal.id else selection.journalIds - journal.id
                onSelectionChange(selection.withEntries(ids, selection.includeUnfiled))
            }
        }
        AssistantCheckRow(stringResource(Res.string.assistant_unfiled), selection.includeUnfiled, enabled) { checked ->
            onSelectionChange(selection.withEntries(selection.journalIds, checked))
        }
        Presence(visible = !availableIds.containsAll(selection.journalIds)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(Res.string.assistant_connect_journal_gone),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        onSelectionChange(selection.withEntries(selection.journalIds intersect availableIds, selection.includeUnfiled))
                    },
                    enabled = enabled,
                ) { Text(stringResource(Res.string.assistant_connect_remove_journal)) }
            }
        }
    }
}

@Composable
private fun AssistantCheckRow(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    LabeledCheckbox(
        checked = checked,
        onCheckedChange = onChange,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium),
        enabled = enabled,
        contentModifier = Modifier.padding(horizontal = Spacing.sm),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Small capability glyphs used to summarize an assistant's access in one line. */
@Composable
internal fun AssistantCapabilityIcons(
    capabilities: Set<AssistantCapability>,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        AssistantCapability.entries.filter { it in capabilities }.forEach { capability ->
            Icon(capability.icon, contentDescription = stringResource(capability.title), modifier = Modifier.size(Spacing.lg))
        }
    }
}
