@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui.watch.v2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import app.logdate.feature.core.settings.ui.watch.WatchIssue
import app.logdate.feature.core.settings.ui.watch.WatchRequestFailure
import app.logdate.feature.core.settings.ui.watch.WatchStatus
import app.logdate.feature.core.settings.ui.watch.WatchStatusCard
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import app.logdate.ui.watch.WatchSetupProvider
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_change_watch
import logdate.client.feature.core.generated.resources.watch_change_watch_description
import logdate.client.feature.core.generated.resources.watch_notifications
import logdate.client.feature.core.generated.resources.watch_settings
import logdate.client.feature.core.generated.resources.watch_v2_access_section
import logdate.client.feature.core.generated.resources.watch_v2_check_again
import logdate.client.feature.core.generated.resources.watch_v2_connection_section
import logdate.client.feature.core.generated.resources.watch_v2_diagnostics
import logdate.client.feature.core.generated.resources.watch_v2_diagnostics_description
import logdate.client.feature.core.generated.resources.watch_v2_experience_section
import logdate.client.feature.core.generated.resources.watch_v2_library
import logdate.client.feature.core.generated.resources.watch_v2_library_description
import logdate.client.feature.core.generated.resources.watch_v2_microphone
import logdate.client.feature.core.generated.resources.watch_v2_microphone_description
import logdate.client.feature.core.generated.resources.watch_v2_notifications_description
import logdate.client.feature.core.generated.resources.watch_v2_prompt_section
import logdate.client.feature.core.generated.resources.watch_v2_reminders
import logdate.client.feature.core.generated.resources.watch_v2_reminders_description
import logdate.client.feature.core.generated.resources.watch_v2_remove
import logdate.client.feature.core.generated.resources.watch_v2_remove_description
import logdate.client.feature.core.generated.resources.watch_v2_tiles
import logdate.client.feature.core.generated.resources.watch_v2_tiles_description
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchCompanionPage(
    status: WatchStatus?,
    requestFailure: WatchRequestFailure?,
    onBack: () -> Unit,
    onAssociate: () -> Unit,
    onInstall: () -> Unit,
    onReminders: () -> Unit,
    onTiles: () -> Unit,
    onMicrophone: () -> Unit,
    onNotifications: () -> Unit,
    onDiagnostics: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    installRequestSent: Boolean = false,
    setupLauncher: ((WatchSetupProvider) -> Boolean)? = null,
    onRetry: () -> Unit = {},
    onConfirmMissing: (String) -> Unit = {},
    onOpenOnWatch: (() -> Unit)? = null,
    onSelectWatch: (String) -> Unit = {},
    onLibrary: (() -> Unit)? = null,
    onUpdateOnWatch: () -> Unit = onInstall,
    onUpdateOnPhone: (() -> Unit)? = null,
    onClearRequestFailure: () -> Unit = {},
    onClearInstallRequestSent: () -> Unit = {},
    onRequestSync: (() -> Unit)? = null,
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    sendingRequest: Boolean = false,
    preferences: (@Composable (captureActions: @Composable () -> Unit) -> Unit)? = null,
) {
    val updateRequired =
        status is WatchStatus.NeedsAttention &&
            (status.issue is WatchIssue.WatchUpdateRequired || status.issue is WatchIssue.PhoneUpdateRequired)
    val verified = status is WatchStatus.Ready || (status is WatchStatus.NeedsAttention && !updateRequired)
    var startedInSetup by rememberSaveable { mutableStateOf(status != null && !verified) }
    var completionDismissed by rememberSaveable { mutableStateOf(false) }
    var changingWatch by rememberSaveable { mutableStateOf(false) }
    var keptWatchNodeId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(status) {
        if (status != null && !verified && !changingWatch) {
            startedInSetup = true
            completionDismissed = false
        }
    }
    val showCompletion = status is WatchStatus.Ready && startedInSetup && !completionDismissed
    val keepWatch: () -> Unit = {
        keptWatchNodeId?.let(onSelectWatch)
        changingWatch = false
    }
    ContentSwap(
        targetState =
            WatchPageFrame(
                inSetup = !verified || showCompletion || changingWatch,
                status = status,
                requestFailure = requestFailure,
            ),
        modifier = modifier,
        contentKey = { it.inSetup },
        label = "watch_companion_page",
    ) { frame ->
        if (frame.inSetup) {
            WatchSetupContent(
                status = frame.status,
                requestFailure = frame.requestFailure,
                installRequestSent = installRequestSent,
                onBack = onBack,
                onAssociate = onAssociate,
                onInstall = onInstall,
                setupLauncher = setupLauncher,
                modifier = Modifier.fillMaxSize(),
                onRetry = onRetry,
                onConfirmMissing = onConfirmMissing,
                onOpenOnWatch = onOpenOnWatch,
                onSelectWatch = onSelectWatch,
                onDiagnostics = onDiagnostics,
                onCompleteDone =
                    if (frame.status is WatchStatus.Ready) {
                        {
                            completionDismissed = true
                            changingWatch = false
                        }
                    } else {
                        null
                    },
                onUpdateOnWatch = onUpdateOnWatch,
                onUpdateOnPhone = onUpdateOnPhone,
                onClearRequestFailure = onClearRequestFailure,
                onClearInstallRequestSent = onClearInstallRequestSent,
                sendingRequest = sendingRequest,
                changingWatch = changingWatch,
                keptWatchNodeId = keptWatchNodeId,
                onKeepWatch = keepWatch,
            )
        } else {
            VerifiedWatchPage(
                status = frame.status,
                requestFailure = frame.requestFailure,
                onBack = onBack,
                onAssociate = onAssociate,
                onInstall = onInstall,
                onReminders = onReminders,
                onTiles = onTiles,
                onMicrophone = onMicrophone,
                onNotifications = onNotifications,
                onDiagnostics = onDiagnostics,
                onRemove = onRemove,
                onChangeWatch = {
                    keptWatchNodeId = frame.status?.nodeId
                    changingWatch = true
                },
                onRetry = onRetry,
                onConfirmMissing = onConfirmMissing,
                onOpenOnWatch = onOpenOnWatch,
                onLibrary = onLibrary,
                onRequestSync = onRequestSync,
                refreshing = refreshing,
                onRefresh = onRefresh,
                preferences = preferences,
            )
        }
    }
}

private data class WatchPageFrame(
    val inSetup: Boolean,
    val status: WatchStatus?,
    val requestFailure: WatchRequestFailure?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VerifiedWatchPage(
    status: WatchStatus?,
    requestFailure: WatchRequestFailure?,
    onBack: () -> Unit,
    onAssociate: () -> Unit,
    onInstall: () -> Unit,
    onReminders: () -> Unit,
    onTiles: () -> Unit,
    onMicrophone: () -> Unit,
    onNotifications: () -> Unit,
    onDiagnostics: () -> Unit,
    onRemove: () -> Unit,
    onChangeWatch: () -> Unit,
    onRetry: () -> Unit,
    onConfirmMissing: (String) -> Unit,
    onOpenOnWatch: (() -> Unit)?,
    onLibrary: (() -> Unit)?,
    onRequestSync: (() -> Unit)?,
    refreshing: Boolean,
    onRefresh: (() -> Unit)?,
    preferences: (@Composable (captureActions: @Composable () -> Unit) -> Unit)?,
) {
    val haptic = LocalHapticFeedback.current
    SettingsScaffold(
        title = stringResource(Res.string.watch_settings),
        onBack = onBack,
        actions = {
            Presence(value = onRefresh, axis = PresenceAxis.Horizontal) { refresh ->
                ContentSwap(targetState = refreshing, contentAlignment = Alignment.Center, label = "watch_refresh") { busy ->
                    if (busy) {
                        LoadingIndicator(modifier = Modifier.padding(end = Spacing.md).size(SettingsDefaults.IconSize))
                    } else {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                refresh()
                            },
                        ) {
                            Icon(imageVector = Icons.Rounded.Refresh, contentDescription = stringResource(Res.string.watch_v2_check_again))
                        }
                    }
                }
            }
        },
        secondaryContent = {
            item(key = "settings") {
                Column(
                    modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                    verticalArrangement = Arrangement.spacedBy(SettingsDefaults.SectionSpacing),
                ) {
                    @StaticBranch(StaticBranchReason.OptionalSlot)
                    if (preferences != null) {
                        preferences {
                            SettingsNavigationItem(
                                stringResource(Res.string.watch_v2_microphone),
                                stringResource(Res.string.watch_v2_microphone_description),
                                icon = { Icon(Icons.Rounded.Mic, null) },
                                onClick = onMicrophone,
                            )
                        }
                        SettingsSection(stringResource(Res.string.watch_v2_access_section)) {
                            SettingsNavigationItem(
                                stringResource(Res.string.watch_v2_tiles),
                                stringResource(Res.string.watch_v2_tiles_description),
                                icon = { Icon(Icons.Rounded.Widgets, null) },
                                onClick = onTiles,
                            )
                        }
                        SettingsSection(stringResource(Res.string.watch_v2_prompt_section)) {
                            SettingsNavigationItem(
                                stringResource(Res.string.watch_v2_reminders),
                                stringResource(Res.string.watch_v2_reminders_description),
                                icon = { Icon(Icons.Rounded.Schedule, null) },
                                onClick = onReminders,
                            )
                            SettingsNavigationItem(
                                stringResource(Res.string.watch_notifications),
                                stringResource(Res.string.watch_v2_notifications_description),
                                icon = { Icon(Icons.Rounded.Notifications, null) },
                                onClick = onNotifications,
                            )
                        }
                    } else {
                        SettingsSection(stringResource(Res.string.watch_v2_experience_section)) {
                            Presence(value = onLibrary) { openLibrary ->
                                SettingsNavigationItem(
                                    stringResource(Res.string.watch_v2_library),
                                    stringResource(Res.string.watch_v2_library_description),
                                    icon = { Icon(Icons.Rounded.Watch, null) },
                                    onClick = openLibrary,
                                )
                            }
                            SettingsNavigationItem(
                                stringResource(Res.string.watch_v2_microphone),
                                stringResource(Res.string.watch_v2_microphone_description),
                                icon = { Icon(Icons.Rounded.Mic, null) },
                                onClick = onMicrophone,
                            )
                            SettingsNavigationItem(
                                stringResource(Res.string.watch_v2_tiles),
                                stringResource(Res.string.watch_v2_tiles_description),
                                icon = { Icon(Icons.Rounded.Widgets, null) },
                                onClick = onTiles,
                            )
                            SettingsNavigationItem(
                                stringResource(Res.string.watch_v2_reminders),
                                stringResource(Res.string.watch_v2_reminders_description),
                                icon = { Icon(Icons.Rounded.Schedule, null) },
                                onClick = onReminders,
                            )
                            SettingsNavigationItem(
                                stringResource(Res.string.watch_notifications),
                                stringResource(Res.string.watch_v2_notifications_description),
                                icon = { Icon(Icons.Rounded.Notifications, null) },
                                onClick = onNotifications,
                            )
                        }
                    }
                }
            }
        },
    ) {
        item(key = "identity") {
            ContentSwap(
                targetState = status,
                modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                contentKey = { it is WatchStatus.Ready },
                label = "watch_identity",
            ) { shownStatus ->
                if (shownStatus is WatchStatus.Ready) {
                    WatchReadyIdentity(shownStatus, onRequestSync)
                } else {
                    WatchStatusCard(
                        shownStatus,
                        requestFailure,
                        onAssociate,
                        onInstall,
                        onRequestSync = onRequestSync,
                        onRetry = onRetry,
                        onConfirmMissing = onConfirmMissing,
                        onOpenOnWatch = onOpenOnWatch,
                        onDiagnostics = onDiagnostics,
                    )
                }
            }
        }
        item(key = "connection") {
            SettingsSection(
                stringResource(Res.string.watch_v2_connection_section),
                modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
            ) {
                SettingsNavigationItem(
                    stringResource(Res.string.watch_change_watch),
                    stringResource(Res.string.watch_change_watch_description),
                    icon = { Icon(Icons.Rounded.SwapHoriz, null) },
                    onClick = onChangeWatch,
                )
                SettingsNavigationItem(
                    stringResource(Res.string.watch_v2_diagnostics),
                    stringResource(Res.string.watch_v2_diagnostics_description),
                    icon = { Icon(Icons.Rounded.Troubleshoot, null) },
                    onClick = onDiagnostics,
                )
                SettingsNavigationItem(
                    stringResource(Res.string.watch_v2_remove),
                    stringResource(Res.string.watch_v2_remove_description),
                    icon = { Icon(Icons.Rounded.DeleteOutline, null) },
                    onClick = onRemove,
                    destructive = true,
                )
            }
        }
    }
}
