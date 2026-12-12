@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui.watch.v2

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.feature.core.settings.ui.watch.WatchIssue
import app.logdate.feature.core.settings.ui.watch.WatchLinkLine
import app.logdate.feature.core.settings.ui.watch.WatchRequestFailure
import app.logdate.feature.core.settings.ui.watch.WatchStatus
import app.logdate.feature.core.settings.ui.watch.WatchStatusCard
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import app.logdate.ui.watch.WatchSetupProvider
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_change_watch
import logdate.client.feature.core.generated.resources.watch_change_watch_description
import logdate.client.feature.core.generated.resources.watch_companion_versions
import logdate.client.feature.core.generated.resources.watch_connected
import logdate.client.feature.core.generated.resources.watch_link_on_its_own
import logdate.client.feature.core.generated.resources.watch_link_through_phone
import logdate.client.feature.core.generated.resources.watch_notifications
import logdate.client.feature.core.generated.resources.watch_out_of_range
import logdate.client.feature.core.generated.resources.watch_settings
import logdate.client.feature.core.generated.resources.watch_sync_now
import logdate.client.feature.core.generated.resources.watch_sync_pending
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
    // Change watch reopens setup at Find your watch over a working watch. It remembers that watch until setup
    // finishes on another one, so choosing it again or backing out of setup goes back to it.
    var changingWatch by rememberSaveable { mutableStateOf(false) }
    var keptWatchNodeId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(status) {
        // While changing watches, the other watch's status is only a look at it: going back must not count as setup.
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
    // Each side keeps the status it was shown for while it leaves, so finishing setup fades the completed step out
    // whole (its Done button included) instead of redrawing it as the page it is handing over to.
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
                // In setup a ready watch is always the completion step, which offers Done.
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

/** Which side of the watch page is shown, and the status it was shown for. */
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
    val identity: @Composable () -> Unit = {
        ContentSwap(targetState = status, contentKey = { it is WatchStatus.Ready }, label = "watch_identity") {
            shownStatus,
            ->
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
    val settings: @Composable () -> Unit = {
        @StaticBranch(StaticBranchReason.OptionalSlot)
        if (preferences != null) {
            preferences {
                SettingsNavigationItem(
                    stringResource(Res.string.watch_v2_microphone),
                    stringResource(Res.string.watch_v2_microphone_description),
                    icon = { Icon(Icons.Default.Mic, null) },
                    onClick = onMicrophone,
                )
            }
            SettingsSection(stringResource(Res.string.watch_v2_access_section)) {
                SettingsNavigationItem(
                    stringResource(Res.string.watch_v2_tiles),
                    stringResource(Res.string.watch_v2_tiles_description),
                    icon = { Icon(Icons.Default.Widgets, null) },
                    onClick = onTiles,
                )
            }
            SettingsSection(stringResource(Res.string.watch_v2_prompt_section)) {
                SettingsNavigationItem(
                    stringResource(Res.string.watch_v2_reminders),
                    stringResource(Res.string.watch_v2_reminders_description),
                    icon = { Icon(Icons.Default.Schedule, null) },
                    onClick = onReminders,
                )
                SettingsNavigationItem(
                    stringResource(Res.string.watch_notifications),
                    stringResource(Res.string.watch_v2_notifications_description),
                    icon = { Icon(Icons.Default.Notifications, null) },
                    onClick = onNotifications,
                )
            }
        } else {
            SettingsSection(stringResource(Res.string.watch_v2_experience_section)) {
                Presence(value = onLibrary) { openLibrary ->
                    SettingsNavigationItem(
                        stringResource(Res.string.watch_v2_library),
                        stringResource(Res.string.watch_v2_library_description),
                        icon = { Icon(Icons.Default.Watch, null) },
                        onClick = openLibrary,
                    )
                }
                SettingsNavigationItem(
                    stringResource(Res.string.watch_v2_microphone),
                    stringResource(Res.string.watch_v2_microphone_description),
                    icon = { Icon(Icons.Default.Mic, null) },
                    onClick = onMicrophone,
                )
                SettingsNavigationItem(
                    stringResource(Res.string.watch_v2_tiles),
                    stringResource(Res.string.watch_v2_tiles_description),
                    icon = { Icon(Icons.Default.Widgets, null) },
                    onClick = onTiles,
                )
                SettingsNavigationItem(
                    stringResource(Res.string.watch_v2_reminders),
                    stringResource(Res.string.watch_v2_reminders_description),
                    icon = { Icon(Icons.Default.Schedule, null) },
                    onClick = onReminders,
                )
                SettingsNavigationItem(
                    stringResource(Res.string.watch_notifications),
                    stringResource(Res.string.watch_v2_notifications_description),
                    icon = { Icon(Icons.Default.Notifications, null) },
                    onClick = onNotifications,
                )
            }
        }
    }
    val connection: @Composable () -> Unit = {
        SettingsSection(stringResource(Res.string.watch_v2_connection_section)) {
            SettingsNavigationItem(
                stringResource(Res.string.watch_change_watch),
                stringResource(Res.string.watch_change_watch_description),
                icon = { Icon(Icons.Default.SwapHoriz, null) },
                onClick = onChangeWatch,
            )
            SettingsNavigationItem(
                stringResource(Res.string.watch_v2_diagnostics),
                stringResource(Res.string.watch_v2_diagnostics_description),
                icon = { Icon(Icons.Default.Troubleshoot, null) },
                onClick = onDiagnostics,
            )
            SettingsNavigationItem(
                stringResource(Res.string.watch_v2_remove),
                stringResource(Res.string.watch_v2_remove_description),
                icon = { Icon(Icons.Default.DeleteOutline, null) },
                onClick = onRemove,
            )
        }
    }
    SettingsScaffold(
        title = stringResource(Res.string.watch_settings),
        onBack = onBack,
        maxContentWidth = 1040.dp,
        actions = {
            Presence(value = onRefresh, axis = PresenceAxis.Horizontal) { refresh ->
                ContentSwap(targetState = refreshing, contentAlignment = Alignment.Center, label = "watch_refresh") {
                    busy,
                    ->
                    if (busy) {
                        LoadingIndicator(
                            modifier = Modifier.padding(end = Spacing.md).size(20.dp),
                        )
                    } else {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                refresh()
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(Res.string.watch_v2_check_again),
                            )
                        }
                    }
                }
            }
        },
    ) {
        item {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)) {
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (maxWidth >= 760.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                        Column(
                            modifier = Modifier.weight(2f),
                            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                        ) {
                            identity()
                            connection()
                        }
                        Column(
                            modifier = Modifier.weight(3f),
                            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                        ) {
                            settings()
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                        identity()
                        settings()
                        connection()
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchReadyIdentity(
    status: WatchStatus.Ready,
    onRequestSync: (() -> Unit)? = null,
) {
    val largeText = LocalDensity.current.fontScale >= 1.6f
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            @StaticBranch(StaticBranchReason.LayoutStructure)
            if (largeText) {
                WatchIdentityIcon()
                WatchIdentityCopy(status, onRequestSync = onRequestSync)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    WatchIdentityIcon()
                    WatchIdentityCopy(status, Modifier.weight(1f), onRequestSync = onRequestSync)
                }
            }
        }
    }
}

@Composable
private fun WatchIdentityIcon() {
    Surface(
        modifier = Modifier.testTag("watch_identity_icon"),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.tertiaryContainer,
    ) {
        Icon(
            Icons.Default.Watch,
            contentDescription = null,
            modifier = Modifier.padding(Spacing.md),
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

@Composable
private fun WatchIdentityCopy(
    status: WatchStatus.Ready,
    modifier: Modifier = Modifier,
    onRequestSync: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val dotColor =
        if (status.nearby) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
                .copy(alpha = 0.5f)
        }
    Column(modifier = modifier, verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(dotColor, CircleShape))
            Text(
                stringResource(if (status.nearby) Res.string.watch_connected else Res.string.watch_out_of_range),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Text(
            status.watchName.replace('_', ' '),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Presence(value = status.link) { link ->
            Text(
                stringResource(
                    if (link == WatchLinkLine.THROUGH_PHONE) {
                        Res.string.watch_link_through_phone
                    } else {
                        Res.string.watch_link_on_its_own
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        val versions =
            if (status.watchVersion != null && status.phoneVersion != null &&
                status.watchVersion != status.phoneVersion
            ) {
                status.watchVersion to status.phoneVersion
            } else {
                null
            }
        Presence(value = versions) { (watchVersion, phoneVersion) ->
            Text(
                stringResource(Res.string.watch_companion_versions, watchVersion, phoneVersion),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
            )
        }
        val waiting = status.sync?.waiting ?: 0
        Presence(value = waiting.takeIf { it > 0 }) { shownWaiting ->
            Text(
                stringResource(Res.string.watch_sync_pending, shownWaiting),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Presence(value = onRequestSync.takeIf { waiting > 0 && status.nearby }) { requestSync ->
            FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    requestSync()
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                    stringResource(Res.string.watch_sync_now),
                    modifier = Modifier.padding(start = Spacing.xs),
                )
            }
        }
    }
}
