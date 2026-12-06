@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.logdate.client.sync.SyncStatus
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.backup_overview_conflicts
import logdate.client.feature.core.generated.resources.backup_overview_pending
import logdate.client.feature.core.generated.resources.sync_review_earlier
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun BackupDetailsSection(
    syncStatus: SyncStatus?,
    archiveStatus: CloudArchiveStatus,
    onReviewIssues: () -> Unit,
    modifier: Modifier = Modifier,
    reviewableIssueCount: Int = 0,
) {
    val state = backupOverviewState(syncStatus, archiveStatus, reviewableIssueCount)
    if (!state.hasDetails) return
    MaterialContainer(modifier = modifier) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
            Presence(value = state.pendingChanges.takeIf { it > 0 }) { pendingChanges ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        stringResource(Res.string.backup_overview_pending),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(pendingChanges.toString(), style = MaterialTheme.typography.titleMedium)
                }
            }
            val currentIssues = (syncStatus?.conflictCount ?: 0) + reviewableIssueCount
            Presence(value = currentIssues.takeIf { it > 0 }) { issues ->
                TextButton(onClick = onReviewIssues, shapes = ButtonDefaults.shapes()) {
                    Text(pluralStringResource(Res.plurals.backup_overview_conflicts, issues, issues))
                }
            }
            val earlierIssues = syncStatus?.earlierConflictCount ?: 0
            Presence(value = earlierIssues.takeIf { it > 0 }) { issues ->
                TextButton(onClick = onReviewIssues, shapes = ButtonDefaults.shapes()) {
                    Text(pluralStringResource(Res.plurals.sync_review_earlier, issues, issues))
                }
            }
        }
    }
}
