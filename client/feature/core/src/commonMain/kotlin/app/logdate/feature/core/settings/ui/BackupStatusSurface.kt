@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.client.sync.SyncStatus
import app.logdate.feature.core.sync.AccountSyncStatus
import app.logdate.feature.core.sync.SyncProgressIndicator
import app.logdate.feature.core.sync.messageResource
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsHeroCard
import app.logdate.ui.common.formatting.clockTime
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import app.logdate.util.formatDateLocalized
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.backup_cloud_title
import logdate.client.feature.core.generated.resources.backup_overview_date_time
import logdate.client.feature.core.generated.resources.backup_overview_last_saved
import logdate.client.feature.core.generated.resources.backup_overview_none
import logdate.client.feature.core.generated.resources.backup_overview_now
import logdate.client.feature.core.generated.resources.cloud_archive_checking_contents
import logdate.client.feature.core.generated.resources.cloud_archive_encrypting
import logdate.client.feature.core.generated.resources.cloud_archive_exporting
import logdate.client.feature.core.generated.resources.cloud_archive_failed_detail
import logdate.client.feature.core.generated.resources.cloud_archive_unavailable_detail
import logdate.client.feature.core.generated.resources.cloud_archive_uploading
import logdate.client.feature.core.generated.resources.data_state_archive_request_failed
import logdate.client.feature.core.generated.resources.data_state_requesting_archive
import logdate.client.feature.core.generated.resources.data_state_requesting_sync
import logdate.client.feature.core.generated.resources.data_state_sync_request_failed
import logdate.client.feature.core.generated.resources.journal_storage_enter_recovery_phrase
import logdate.client.feature.core.generated.resources.sync_account_mobile_data
import logdate.client.feature.core.generated.resources.sync_account_storage_unsupported_detail
import logdate.client.feature.core.generated.resources.sync_account_update_app
import logdate.client.feature.core.generated.resources.sync_heading_background
import logdate.client.feature.core.generated.resources.sync_heading_failed
import logdate.client.feature.core.generated.resources.sync_heading_offline
import logdate.client.feature.core.generated.resources.sync_heading_storage
import logdate.client.feature.core.generated.resources.sync_heading_update
import logdate.client.feature.core.generated.resources.sync_heading_wifi
import logdate.client.feature.core.generated.resources.sync_retry_automatic_detail
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

@Composable
internal fun BackupStatusItem(
    syncStatus: SyncStatus?,
    cloudArchiveStatus: CloudArchiveStatus,
    onSyncUsingMobileData: () -> Unit = {},
    onArchiveBackupNow: () -> Unit = {},
    modifier: Modifier = Modifier,
    onUpdateApp: (() -> Unit)? = null,
    onEnterRecoveryPhrase: (() -> Unit)? = null,
    reviewableIssueCount: Int = 0,
    syncRequest: SyncRequestState = SyncRequestState.Idle,
    archiveRequest: ArchiveRequestState = ArchiveRequestState.Idle,
) {
    val status = backupStatus(syncStatus, cloudArchiveStatus)
    val showArchiveRetry = cloudArchiveStatus.needsManualRetry && status == AccountSyncStatus.UNKNOWN
    val archiveProgress = cloudArchiveStatus.progress.takeIf { cloudArchiveStatus.phase == CloudArchivePhase.RUNNING }
    val noSavedBackup = cloudArchiveStatus.phase == CloudArchivePhase.NEVER_BACKED_UP && status == AccountSyncStatus.CHECKING
    val savedBackupAvailable =
        cloudArchiveStatus.phase == CloudArchivePhase.COMPLETE &&
            cloudArchiveStatus.lastCompletedAt != null &&
            status in setOf(AccountSyncStatus.CHECKING, AccountSyncStatus.WAITING, AccountSyncStatus.UP_TO_DATE)
    val title =
        if (noSavedBackup) {
            Res.string.backup_overview_none
        } else if (savedBackupAvailable) {
            Res.string.backup_overview_last_saved
        } else {
            when (status) {
                AccountSyncStatus.WAITING_FOR_WIFI -> Res.string.sync_heading_wifi

                AccountSyncStatus.OFFLINE -> Res.string.sync_heading_offline

                AccountSyncStatus.BACKGROUND_RESTRICTED -> Res.string.sync_heading_background

                AccountSyncStatus.STORAGE_FULL -> Res.string.sync_heading_storage

                AccountSyncStatus.ACCOUNT_STORAGE_UNSUPPORTED -> Res.string.sync_heading_update

                AccountSyncStatus.UNKNOWN, AccountSyncStatus.SERVER_UNAVAILABLE, AccountSyncStatus.CONNECTION_UNAVAILABLE,
                AccountSyncStatus.DEVICE_ACCESS_REQUIRED, AccountSyncStatus.CONFLICT, AccountSyncStatus.LOCAL_DATA_UNAVAILABLE,
                AccountSyncStatus.MEDIA_TOO_LARGE,
                -> Res.string.sync_heading_failed

                else -> status.messageResource()
            }
        }
    val icon =
        when {
            status == AccountSyncStatus.SYNCING -> {
                null
            }

            savedBackupAvailable -> {
                Icons.Rounded.CloudDone
            }

            else -> {
                when (status) {
                    AccountSyncStatus.UP_TO_DATE -> Icons.Rounded.CloudDone
                    AccountSyncStatus.RECOVERING -> Icons.Rounded.CloudSync
                    AccountSyncStatus.WAITING_FOR_WIFI -> Icons.Rounded.Wifi
                    AccountSyncStatus.OFFLINE -> Icons.Rounded.CloudOff
                    AccountSyncStatus.BACKGROUND_RESTRICTED -> Icons.Rounded.DataSaverOn
                    AccountSyncStatus.WAITING -> Icons.Rounded.Schedule
                    AccountSyncStatus.ACCOUNT_STORAGE_UNSUPPORTED -> Icons.Rounded.SystemUpdate
                    else -> Icons.Rounded.CloudSync
                }
            }
        }
    val detail =
        when {
            showArchiveRetry -> {
                if (cloudArchiveStatus.phase == CloudArchivePhase.FAILED) {
                    Res.string.cloud_archive_failed_detail
                } else {
                    Res.string.cloud_archive_unavailable_detail
                }
            }

            title != status.messageResource() && !noSavedBackup && !savedBackupAvailable -> {
                when (status) {
                    AccountSyncStatus.ACCOUNT_STORAGE_UNSUPPORTED -> Res.string.sync_account_storage_unsupported_detail
                    AccountSyncStatus.UNKNOWN -> Res.string.sync_retry_automatic_detail
                    else -> status.messageResource()
                }
            }

            else -> {
                null
            }
        }
    val phraseRecoveryAvailable =
        status == AccountSyncStatus.KEY_RECOVERY_REQUIRED || status == AccountSyncStatus.DEVICE_ACCESS_REQUIRED
    val hasActions =
        status == AccountSyncStatus.WAITING_FOR_WIFI ||
            (onEnterRecoveryPhrase != null && phraseRecoveryAvailable) ||
            (onUpdateApp != null && status == AccountSyncStatus.ACCOUNT_STORAGE_UNSUPPORTED) ||
            backupOverviewState(syncStatus, cloudArchiveStatus, reviewableIssueCount).canBackUpNow

    SettingsHeroCard(
        title = stringResource(Res.string.backup_cloud_title),
        modifier = modifier.testTag("backup_cloud_status").semantics { liveRegion = LiveRegionMode.Polite },
        badge = {
            Box(Modifier.size(SettingsDefaults.IconBadgeSize), contentAlignment = Alignment.Center) {
                ContentSwap(targetState = icon, contentAlignment = Alignment.Center) { shownIcon ->
                    if (shownIcon == null) {
                        SyncProgressIndicator(
                            total =
                                if (archiveProgress != null) {
                                    archiveProgress.fraction?.let { 1000 }
                                } else if (syncStatus?.isSyncing == true) {
                                    syncStatus.totalForRun
                                } else {
                                    null
                                },
                            completed =
                                if (archiveProgress != null) {
                                    ((archiveProgress.fraction ?: 0f) * 1000).toInt()
                                } else if (syncStatus?.isSyncing == true) {
                                    syncStatus.completedInRun
                                } else {
                                    0
                                },
                            modifier = Modifier.size(28.dp),
                        )
                    } else {
                        Icon(
                            shownIcon,
                            null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(SettingsDefaults.IconSize),
                        )
                    }
                }
            }
        },
        content = {
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Presence(value = cloudArchiveStatus.lastCompletedAt) { lastSavedAt ->
                    Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs)) {
                        val lastSaved = Instant.fromEpochMilliseconds(lastSavedAt)
                        Presence(visible = !savedBackupAvailable) {
                            Text(stringResource(Res.string.backup_overview_last_saved), style = MaterialTheme.typography.labelLarge)
                        }
                        Text(
                            stringResource(
                                Res.string.backup_overview_date_time,
                                formatDateLocalized(lastSaved.toLocalDateTime(TimeZone.currentSystemDefault()).date),
                                lastSaved.clockTime(),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                Presence(value = archiveProgress) { progress ->
                    val stage =
                        when (progress.stage) {
                            CloudArchiveStage.CHECKING -> Res.string.cloud_archive_checking_contents
                            CloudArchiveStage.EXPORTING -> Res.string.cloud_archive_exporting
                            CloudArchiveStage.ENCRYPTING -> Res.string.cloud_archive_encrypting
                            CloudArchiveStage.UPLOADING -> Res.string.cloud_archive_uploading
                        }
                    Text(stringResource(stage), style = MaterialTheme.typography.bodyMedium)
                }
                Presence(value = detail) { shownDetail ->
                    Text(
                        stringResource(shownDetail),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Presence(visible = syncRequest == SyncRequestState.Failed) {
                    Text(stringResource(Res.string.data_state_sync_request_failed), color = MaterialTheme.colorScheme.error)
                }
                Presence(visible = archiveRequest == ArchiveRequestState.Failed) {
                    Text(stringResource(Res.string.data_state_archive_request_failed), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        actions =
            if (hasActions) {
                {
                    Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm), modifier = Modifier.fillMaxWidth()) {
                        Presence(visible = status == AccountSyncStatus.WAITING_FOR_WIFI) {
                            FilledTonalButton(
                                onClick = onSyncUsingMobileData,
                                enabled = syncRequest != SyncRequestState.Requesting,
                                shape = MaterialTheme.shapes.large,
                                modifier = Modifier.fillMaxWidth().heightIn(min = SettingsDefaults.MinimumTouchTarget),
                            ) {
                                Text(
                                    stringResource(
                                        if (syncRequest == SyncRequestState.Requesting) {
                                            Res.string.data_state_requesting_sync
                                        } else {
                                            Res.string.sync_account_mobile_data
                                        },
                                    ),
                                )
                            }
                        }
                        Presence(value = onEnterRecoveryPhrase?.takeIf { phraseRecoveryAvailable }) { enterRecoveryPhrase ->
                            Button(
                                onClick = enterRecoveryPhrase,
                                shape = MaterialTheme.shapes.large,
                                modifier = Modifier.fillMaxWidth().heightIn(min = SettingsDefaults.MinimumTouchTarget),
                            ) { Text(stringResource(Res.string.journal_storage_enter_recovery_phrase)) }
                        }
                        Presence(value = onUpdateApp?.takeIf { status == AccountSyncStatus.ACCOUNT_STORAGE_UNSUPPORTED }) { updateApp ->
                            Button(
                                onClick = updateApp,
                                shape = MaterialTheme.shapes.large,
                                modifier = Modifier.fillMaxWidth().heightIn(min = SettingsDefaults.MinimumTouchTarget),
                            ) { Text(stringResource(Res.string.sync_account_update_app)) }
                        }
                        Presence(visible = backupOverviewState(syncStatus, cloudArchiveStatus, reviewableIssueCount).canBackUpNow) {
                            Button(
                                onClick = onArchiveBackupNow,
                                enabled = archiveRequest != ArchiveRequestState.Requesting,
                                shape = MaterialTheme.shapes.large,
                                modifier = Modifier.fillMaxWidth().heightIn(min = SettingsDefaults.MinimumTouchTarget),
                            ) {
                                Text(
                                    stringResource(
                                        if (archiveRequest == ArchiveRequestState.Requesting) {
                                            Res.string.data_state_requesting_archive
                                        } else {
                                            Res.string.backup_overview_now
                                        },
                                    ),
                                )
                            }
                        }
                    }
                }
            } else {
                null
            },
    )
}
