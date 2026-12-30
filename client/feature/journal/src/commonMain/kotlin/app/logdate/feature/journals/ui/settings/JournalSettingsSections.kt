@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.journals.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.feature.journals.ui.JournalCover
import app.logdate.shared.model.Journal
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.AspectRatios
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsDestructiveItem
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsSubsection
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import app.logdate.util.toReadableDateShort
import logdate.client.feature.journal.generated.resources.Res
import logdate.client.feature.journal.generated.resources.danger_zone
import logdate.client.feature.journal.generated.resources.description
import logdate.client.feature.journal.generated.resources.enter_a_descriptive_name_for_your_journal
import logdate.client.feature.journal.generated.resources.journal_delete_action
import logdate.client.feature.journal.generated.resources.journal_delete_permanent_description
import logdate.client.feature.journal.generated.resources.journal_description_hint
import logdate.client.feature.journal.generated.resources.journal_insights_entries
import logdate.client.feature.journal.generated.resources.journal_insights_photos
import logdate.client.feature.journal.generated.resources.journal_insights_recordings
import logdate.client.feature.journal.generated.resources.journal_insights_texts
import logdate.client.feature.journal.generated.resources.journal_insights_title
import logdate.client.feature.journal.generated.resources.journal_insights_videos
import logdate.client.feature.journal.generated.resources.journal_name
import logdate.client.feature.journal.generated.resources.journal_share_action
import logdate.client.feature.journal.generated.resources.journal_visibility_private
import logdate.client.feature.journal.generated.resources.journal_visibility_shared_hint
import logdate.client.feature.journal.generated.resources.visibility
import logdate.client.ui.generated.resources.common_cancel
import logdate.client.ui.generated.resources.common_delete
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

@Composable
internal fun JournalInsightsCard(
    insights: JournalInsights,
    modifier: Modifier = Modifier,
) {
    SettingsSummaryCard(
        modifier = modifier,
        title = stringResource(Res.string.journal_insights_title),
    ) {
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
            Text(
                text = stringResource(Res.string.journal_insights_entries, insights.entryCount),
                style = MaterialTheme.typography.headlineMedium,
            )

            FlowRow(
                horizontalArrangement = PresenceArrangement.spacedBy(Spacing.lg),
                verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs),
            ) {
                Presence(visible = insights.textCount > 0) {
                    Text(
                        text = stringResource(Res.string.journal_insights_texts, insights.textCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Presence(visible = insights.imageCount > 0) {
                    Text(
                        text = stringResource(Res.string.journal_insights_photos, insights.imageCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Presence(visible = insights.videoCount > 0) {
                    Text(
                        text = stringResource(Res.string.journal_insights_videos, insights.videoCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Presence(visible = insights.audioCount > 0) {
                    Text(
                        text = stringResource(Res.string.journal_insights_recordings, insights.audioCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val dateRange =
                insights.oldestEntry?.let { oldest ->
                    insights.newestEntry?.let { newest -> "${oldest.toReadableDateShort()} — ${newest.toReadableDateShort()}" }
                }
            Presence(value = dateRange) { range ->
                Text(
                    text = range,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun JournalPrivacySettings(
    canShareJournal: Boolean,
    modifier: Modifier = Modifier,
) {
    SettingsSubsection(
        title = stringResource(Res.string.visibility),
        modifier = modifier,
    ) {
        SettingsFactRow(
            icon = Icons.Rounded.Lock,
            title = stringResource(Res.string.journal_visibility_private).takeIf { canShareJournal },
            text =
                if (canShareJournal) {
                    stringResource(Res.string.journal_visibility_shared_hint)
                } else {
                    stringResource(Res.string.journal_visibility_private)
                },
        )
    }
}

@Composable
internal fun JournalDangerZone(
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsSubsection(
        title = stringResource(Res.string.danger_zone),
        modifier = modifier,
    ) {
        MaterialContainer {
            SettingsDestructiveItem(
                title = stringResource(Res.string.journal_delete_action),
                description = stringResource(Res.string.journal_delete_permanent_description),
                icon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                onClick = onDeleteClick,
            )
        }
    }
}

@Composable
internal fun JournalOverviewSection(
    journal: Journal,
    modifier: Modifier = Modifier,
    onShareJournal: (() -> Unit)? = null,
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.md),
        contentAlignment = Alignment.Center,
    ) {
        val availableWidth = maxWidth

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().aspectRatio(AspectRatios.RATIO_1_1),
                contentAlignment = Alignment.Center,
            ) {
                JournalCover(
                    journal = journal,
                    modifier =
                        Modifier
                            .widthIn(max = availableWidth - Spacing.xl)
                            .padding(Spacing.md),
                    elevation = 4.dp,
                )
            }

            // A journal link reaches someone else only when the server hosts shared journals.
            @StaticBranch(StaticBranchReason.OptionalSlot)
            if (onShareJournal != null) {
                ElevatedButton(
                    onClick = onShareJournal,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.padding(end = Spacing.sm),
                    )
                    Text(stringResource(Res.string.journal_share_action))
                }
            }
        }
    }
}

@Composable
internal fun JournalNameField(
    journalName: String,
    onNameChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTextField(
        value = journalName,
        onValueChange = { onNameChange(it) },
        label = { Text(stringResource(Res.string.journal_name)) },
        textStyle = MaterialTheme.typography.headlineMedium,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        supportingText = {
            Text(stringResource(Res.string.enter_a_descriptive_name_for_your_journal))
        },
    )
}

@Composable
internal fun JournalDescriptionField(
    description: String,
    onDescriptionChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTextField(
        value = description,
        onValueChange = { onDescriptionChange(it) },
        label = { Text(stringResource(Res.string.description)) },
        textStyle = MaterialTheme.typography.bodyLarge,
        modifier = modifier.fillMaxWidth(),
        minLines = 2,
        supportingText = {
            Text(stringResource(Res.string.journal_description_hint))
        },
        singleLine = false,
    )
}

/**
 * A confirmation dialog for deleting a journal.
 */
@Composable
fun DeleteConfirmationDialog(
    onDismissRequest: () -> Unit,
    onConfirmation: () -> Unit,
) {
    AlertDialog(
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
            )
        },
        title = {
            Text(stringResource(Res.string.journal_delete_action), modifier = Modifier.headingText())
        },
        text = {
            Text(stringResource(Res.string.journal_delete_permanent_description))
        },
        confirmButton = {
            TextButton(
                onClick = onConfirmation,
                colors =
                    ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(UiRes.string.common_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(UiRes.string.common_cancel))
            }
        },
        onDismissRequest = onDismissRequest,
    )
}
