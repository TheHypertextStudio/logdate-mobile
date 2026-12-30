package app.logdate.feature.core.settings.ui.watch.v2

import androidx.compose.runtime.Composable
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_v2_action_sent_install
import logdate.client.feature.core.generated.resources.watch_v2_action_sent_open
import logdate.client.feature.core.generated.resources.watch_v2_action_sent_pair
import logdate.client.feature.core.generated.resources.watch_v2_action_sent_sync
import logdate.client.feature.core.generated.resources.watch_v2_action_sent_update_phone
import logdate.client.feature.core.generated.resources.watch_v2_action_sent_update_watch
import logdate.client.feature.core.generated.resources.watch_v2_check_app_version
import logdate.client.feature.core.generated.resources.watch_v2_check_connection
import logdate.client.feature.core.generated.resources.watch_v2_check_notifications
import logdate.client.feature.core.generated.resources.watch_v2_check_sync
import logdate.client.feature.core.generated.resources.watch_v2_detail_app_version_missing
import logdate.client.feature.core.generated.resources.watch_v2_detail_app_version_ok_diff
import logdate.client.feature.core.generated.resources.watch_v2_detail_app_version_ok_installed
import logdate.client.feature.core.generated.resources.watch_v2_detail_app_version_ok_same
import logdate.client.feature.core.generated.resources.watch_v2_detail_app_version_unknown
import logdate.client.feature.core.generated.resources.watch_v2_detail_app_version_update_phone
import logdate.client.feature.core.generated.resources.watch_v2_detail_app_version_update_phone_versions
import logdate.client.feature.core.generated.resources.watch_v2_detail_app_version_update_watch
import logdate.client.feature.core.generated.resources.watch_v2_detail_app_version_update_watch_versions
import logdate.client.feature.core.generated.resources.watch_v2_detail_connection_missing_app
import logdate.client.feature.core.generated.resources.watch_v2_detail_connection_needs_pair
import logdate.client.feature.core.generated.resources.watch_v2_detail_connection_ok
import logdate.client.feature.core.generated.resources.watch_v2_detail_connection_unresponsive
import logdate.client.feature.core.generated.resources.watch_v2_detail_notifications_ok
import logdate.client.feature.core.generated.resources.watch_v2_detail_notifications_waiting
import logdate.client.feature.core.generated.resources.watch_v2_detail_sync_failed
import logdate.client.feature.core.generated.resources.watch_v2_detail_sync_ok
import logdate.client.feature.core.generated.resources.watch_v2_detail_sync_pending
import logdate.client.feature.core.generated.resources.watch_v2_detail_sync_waiting
import logdate.client.feature.core.generated.resources.watch_v2_fix_install
import logdate.client.feature.core.generated.resources.watch_v2_fix_open
import logdate.client.feature.core.generated.resources.watch_v2_fix_pair
import logdate.client.feature.core.generated.resources.watch_v2_fix_sync
import logdate.client.feature.core.generated.resources.watch_v2_fix_update_phone
import logdate.client.feature.core.generated.resources.watch_v2_fix_update_watch
import logdate.client.feature.core.generated.resources.watch_v2_notifications_fix
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun WatchDiagnosticDetail.message(): String =
    when (this) {
        is WatchDiagnosticDetail.VersionSame -> {
            stringResource(Res.string.watch_v2_detail_app_version_ok_same, version)
        }

        is WatchDiagnosticDetail.VersionCompatibleDifferent -> {
            stringResource(Res.string.watch_v2_detail_app_version_ok_diff, watchVersion, phoneVersion)
        }

        is WatchDiagnosticDetail.AppInstalled -> {
            stringResource(Res.string.watch_v2_detail_app_version_ok_installed, watchName)
        }

        is WatchDiagnosticDetail.AppMissing -> {
            stringResource(Res.string.watch_v2_detail_app_version_missing, watchName)
        }

        is WatchDiagnosticDetail.AppUnconfirmed -> {
            stringResource(Res.string.watch_v2_detail_app_version_unknown, watchName)
        }

        is WatchDiagnosticDetail.WatchNeedsUpdate -> {
            if (watchVersion != null && phoneVersion != null) {
                stringResource(Res.string.watch_v2_detail_app_version_update_watch_versions, watchVersion, phoneVersion)
            } else {
                stringResource(Res.string.watch_v2_detail_app_version_update_watch)
            }
        }

        is WatchDiagnosticDetail.PhoneNeedsUpdate -> {
            if (watchVersion != null && phoneVersion != null) {
                stringResource(Res.string.watch_v2_detail_app_version_update_phone_versions, watchVersion, phoneVersion)
            } else {
                stringResource(Res.string.watch_v2_detail_app_version_update_phone)
            }
        }

        is WatchDiagnosticDetail.ConnectionReady -> {
            stringResource(Res.string.watch_v2_detail_connection_ok, watchName)
        }

        is WatchDiagnosticDetail.ConnectionNeedsLink -> {
            stringResource(Res.string.watch_v2_detail_connection_needs_pair, watchName)
        }

        is WatchDiagnosticDetail.ConnectionUnresponsive -> {
            stringResource(Res.string.watch_v2_detail_connection_unresponsive, watchName)
        }

        is WatchDiagnosticDetail.ConnectionWaitingOnApp -> {
            stringResource(Res.string.watch_v2_detail_connection_missing_app, watchName)
        }

        WatchDiagnosticDetail.SyncUpToDate -> {
            stringResource(Res.string.watch_v2_detail_sync_ok)
        }

        is WatchDiagnosticDetail.SyncPending -> {
            pluralStringResource(Res.plurals.watch_v2_detail_sync_pending, waiting, waiting)
        }

        is WatchDiagnosticDetail.SyncFailed -> {
            pluralStringResource(Res.plurals.watch_v2_detail_sync_failed, failed, failed)
        }

        WatchDiagnosticDetail.SyncWaitingOnConnection -> {
            stringResource(Res.string.watch_v2_detail_sync_waiting)
        }

        WatchDiagnosticDetail.NotificationsAllowed -> {
            stringResource(Res.string.watch_v2_detail_notifications_ok)
        }

        WatchDiagnosticDetail.NotificationsDisabled -> {
            stringResource(Res.string.watch_v2_notifications_fix)
        }

        WatchDiagnosticDetail.NotificationsWaitingOnConnection -> {
            stringResource(Res.string.watch_v2_detail_notifications_waiting)
        }
    }

internal fun WatchDiagnosticCheck.title() =
    when (this) {
        WatchDiagnosticCheck.APP_VERSION -> Res.string.watch_v2_check_app_version
        WatchDiagnosticCheck.CONNECTION -> Res.string.watch_v2_check_connection
        WatchDiagnosticCheck.SYNC -> Res.string.watch_v2_check_sync
        WatchDiagnosticCheck.NOTIFICATIONS -> Res.string.watch_v2_check_notifications
    }

internal fun WatchDiagnosticFix.label() =
    when (this) {
        WatchDiagnosticFix.PAIR -> Res.string.watch_v2_fix_pair
        WatchDiagnosticFix.INSTALL -> Res.string.watch_v2_fix_install
        WatchDiagnosticFix.UPDATE_WATCH -> Res.string.watch_v2_fix_update_watch
        WatchDiagnosticFix.UPDATE_PHONE -> Res.string.watch_v2_fix_update_phone
        WatchDiagnosticFix.OPEN_WATCH -> Res.string.watch_v2_fix_open
        WatchDiagnosticFix.SYNC -> Res.string.watch_v2_fix_sync
    }

internal fun WatchDiagnosticFix.sentResource() =
    when (this) {
        WatchDiagnosticFix.PAIR -> Res.string.watch_v2_action_sent_pair
        WatchDiagnosticFix.INSTALL -> Res.string.watch_v2_action_sent_install
        WatchDiagnosticFix.UPDATE_WATCH -> Res.string.watch_v2_action_sent_update_watch
        WatchDiagnosticFix.UPDATE_PHONE -> Res.string.watch_v2_action_sent_update_phone
        WatchDiagnosticFix.OPEN_WATCH -> Res.string.watch_v2_action_sent_open
        WatchDiagnosticFix.SYNC -> Res.string.watch_v2_action_sent_sync
    }
