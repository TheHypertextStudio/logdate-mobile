@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui.watch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.domain.watch.SharedPreferenceKey
import app.logdate.feature.core.settings.ui.watch.v2.SearchingPicture
import app.logdate.feature.core.settings.ui.watch.v2.WatchCompanionPage
import app.logdate.feature.core.settings.ui.watch.v2.WatchCompanionPreferencesViewModel
import app.logdate.feature.core.settings.ui.watch.v2.WatchCompanionSections
import app.logdate.feature.core.settings.ui.watch.v2.WatchFlowScaffold
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import app.logdate.ui.watch.rememberPhonePlayStoreLauncher
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_help
import logdate.client.feature.core.generated.resources.watch_loading
import logdate.client.feature.core.generated.resources.watch_notifications
import logdate.client.feature.core.generated.resources.watch_notifications_description
import logdate.client.feature.core.generated.resources.watch_notifications_title
import logdate.client.feature.core.generated.resources.watch_settings
import logdate.client.feature.core.generated.resources.watch_troubleshooting
import logdate.client.feature.core.generated.resources.watch_troubleshooting_description
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun WatchSettingsScreen(
    onBack: () -> Unit,
    onNavigateToNotifications: () -> Unit,
    onNavigateToTroubleshooting: () -> Unit,
    viewModel: WatchSettingsViewModel = koinViewModel(),
    modifier: Modifier = Modifier,
    onNavigateToReminders: () -> Unit = {},
    onNavigateToTiles: () -> Unit = {},
    onNavigateToMicrophone: () -> Unit = {},
    onNavigateToLibrary: () -> Unit = {},
    onNavigateToRemove: () -> Unit = {},
    onNavigateToConnectionCheck: () -> Unit = onNavigateToTroubleshooting,
) {
    val flags = koinInject<FeatureFlagStore>()
    val redesign by remember(flags) { flags.observe(FeatureFlag.WATCH_EXPERIENCE_V2) }.collectAsStateWithLifecycle(null)
    val status by viewModel.status.collectAsStateWithLifecycle()
    val requestFailure by viewModel.requestFailure.collectAsStateWithLifecycle()
    val installRequestSent by viewModel.installRequestSent.collectAsStateWithLifecycle()
    val sendingRequest by viewModel.sendingRequest.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val phonePlayStoreLauncher = rememberPhonePlayStoreLauncher()

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    ContentSwap(targetState = redesign, modifier = modifier, label = "watch_settings_version") { useRedesign ->
        if (useRedesign == null) {
            WatchFlowScaffold(
                title = stringResource(Res.string.watch_loading),
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
                picture = { SearchingPicture(it) },
            ) {}
        } else if (useRedesign) {
            WatchCompanionPage(
                status,
                requestFailure,
                onBack,
                viewModel::beginAssociation,
                viewModel::installAppOnWatch,
                onNavigateToReminders,
                onNavigateToTiles,
                onNavigateToMicrophone,
                onNavigateToNotifications,
                onNavigateToConnectionCheck,
                onNavigateToRemove,
                Modifier,
                installRequestSent,
                onRetry = viewModel::refresh,
                onConfirmMissing = viewModel::confirmMissingAppAndInstall,
                onOpenOnWatch = viewModel::openAppOnWatch,
                onSelectWatch = viewModel::selectWatch,
                onLibrary = onNavigateToLibrary,
                onUpdateOnWatch = viewModel::updateAppOnWatch,
                onUpdateOnPhone = { phonePlayStoreLauncher?.invoke() },
                onClearRequestFailure = viewModel::clearRequestFailure,
                onClearInstallRequestSent = viewModel::clearInstallRequestSent,
                onRequestSync = viewModel::requestSync,
                refreshing = refreshing,
                onRefresh = viewModel::refresh,
                sendingRequest = sendingRequest,
            )
        } else {
            WatchSettingsContent(
                status = status,
                requestFailure = requestFailure,
                onBack = onBack,
                onBeginAssociation = viewModel::beginAssociation,
                onRequestSync = viewModel::requestSync,
                onInstallOnWatch = viewModel::installAppOnWatch,
                onRetry = viewModel::refresh,
                onConfirmMissing = viewModel::confirmMissingAppAndInstall,
                onOpenOnWatch = viewModel::openAppOnWatch,
                onNavigateToNotifications = onNavigateToNotifications,
                onNavigateToTroubleshooting = onNavigateToTroubleshooting,
                companionSettings =
                    if (useRedesign) {
                        { WatchCompanionSettings() }
                    } else {
                        null
                    },
            )
        }
    }
}

@Composable
private fun WatchCompanionSettings(
    captureActions: @Composable () -> Unit = {},
    viewModel: WatchCompanionPreferencesViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    WatchCompanionSections(
        state = state,
        saving = saving,
        saveFailed = saveFailed,
        onDays = { viewModel.set(SharedPreferenceKey.WindowDays, it) },
        onThisDay = { viewModel.set(SharedPreferenceKey.WindowOnThisDay, it) },
        onRewind = { viewModel.set(SharedPreferenceKey.WindowRewind, it) },
        onPlaces = { viewModel.set(SharedPreferenceKey.CapturePlaces, it) },
        onMood = { viewModel.set(SharedPreferenceKey.MoodAfterRecording, it) },
        onAudioDownloads = { viewModel.set(SharedPreferenceKey.AudioDownloadPolicy, it.stored) },
        captureActions = captureActions,
    )
}

@Composable
fun WatchSettingsContent(
    status: WatchStatus?,
    requestFailure: WatchRequestFailure?,
    onBack: () -> Unit,
    onBeginAssociation: () -> Unit,
    onRequestSync: () -> Unit,
    onInstallOnWatch: () -> Unit,
    onNavigateToNotifications: () -> Unit,
    onNavigateToTroubleshooting: () -> Unit,
    modifier: Modifier = Modifier,
    companionSettings: (@Composable () -> Unit)? = null,
    onRetry: () -> Unit = {},
    onConfirmMissing: (String) -> Unit = {},
    onOpenOnWatch: (() -> Unit)? = null,
) {
    FoldableBookLayout(
        modifier = modifier.fillMaxSize(),
        minPaneWidth = 320.dp,
        startPane = {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
            ) {
                WatchStatusCard(
                    status = status,
                    requestFailure = requestFailure,
                    onBeginAssociation = onBeginAssociation,
                    onInstallOnWatch = onInstallOnWatch,
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                    onRequestSync = onRequestSync,
                    onRetry = onRetry,
                    onConfirmMissing = onConfirmMissing,
                    onOpenOnWatch = onOpenOnWatch,
                    onDiagnostics = onNavigateToTroubleshooting,
                )
            }
        },
        endPane = {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = Spacing.lg),
                verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg),
            ) {
                Presence(value = companionSettings.takeIf { status.hasLogDate() }) { settings -> settings() }
                WatchConnectedSections(onNavigateToNotifications)
                WatchTroubleshootingSection(onNavigateToTroubleshooting)
            }
        },
        standardContent = {
            SettingsScaffold(
                title = stringResource(Res.string.watch_settings),
                onBack = onBack,
                modifier = modifier,
            ) {
                item {
                    WatchStatusCard(
                        status = status,
                        requestFailure = requestFailure,
                        onBeginAssociation = onBeginAssociation,
                        onInstallOnWatch = onInstallOnWatch,
                        modifier = Modifier.padding(horizontal = Spacing.lg),
                        onRequestSync = onRequestSync,
                        onRetry = onRetry,
                        onConfirmMissing = onConfirmMissing,
                        onOpenOnWatch = onOpenOnWatch,
                        onDiagnostics = onNavigateToTroubleshooting,
                    )
                }
                if (status.hasLogDate()) {
                    companionSettings?.let { settings -> item { settings() } }
                    item {
                        WatchConnectedSections(onNavigateToNotifications)
                    }
                }
                item {
                    WatchTroubleshootingSection(onNavigateToTroubleshooting)
                }
            }
        },
    )
}

/** Notification settings exist only for a watch that has LogDate. */
private fun WatchStatus?.hasLogDate(): Boolean = this is WatchStatus.Ready || this is WatchStatus.NeedsAttention

@Composable
private fun WatchConnectedSections(onNavigateToNotifications: () -> Unit) {
    SettingsSection(
        title = stringResource(Res.string.watch_notifications),
        modifier = Modifier.padding(horizontal = Spacing.lg),
    ) {
        SettingsNavigationItem(
            title = stringResource(Res.string.watch_notifications_title),
            description = stringResource(Res.string.watch_notifications_description),
            onClick = onNavigateToNotifications,
        )
    }
}

@Composable
private fun WatchTroubleshootingSection(onNavigateToTroubleshooting: () -> Unit) {
    SettingsSection(
        title = stringResource(Res.string.watch_help),
        modifier = Modifier.padding(horizontal = Spacing.lg),
    ) {
        SettingsNavigationItem(
            title = stringResource(Res.string.watch_troubleshooting),
            description = stringResource(Res.string.watch_troubleshooting_description),
            onClick = onNavigateToTroubleshooting,
        )
    }
}
