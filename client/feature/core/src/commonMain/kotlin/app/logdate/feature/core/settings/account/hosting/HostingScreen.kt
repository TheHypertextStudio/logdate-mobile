@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.hosting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.feature.core.settings.account.ConnectedServerInfo
import app.logdate.feature.core.settings.account.ServerHealth
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.bluesky_migration_entry_description
import logdate.client.feature.core.generated.resources.bluesky_migration_entry_title
import logdate.client.feature.core.generated.resources.hosting_address
import logdate.client.feature.core.generated.resources.hosting_check_again
import logdate.client.feature.core.generated.resources.hosting_check_failed
import logdate.client.feature.core.generated.resources.hosting_checking
import logdate.client.feature.core.generated.resources.hosting_connected
import logdate.client.feature.core.generated.resources.hosting_connected_version
import logdate.client.feature.core.generated.resources.hosting_intro
import logdate.client.feature.core.generated.resources.hosting_move_section_title
import logdate.client.feature.core.generated.resources.hosting_not_checked
import logdate.client.feature.core.generated.resources.hosting_status
import logdate.client.feature.core.generated.resources.hosting_title
import logdate.client.feature.core.generated.resources.hosting_unreachable
import logdate.client.feature.core.generated.resources.move_hosting_row_description
import logdate.client.feature.core.generated.resources.move_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Shows the server the account lives on and whether it is answering. */
@Composable
fun HostingScreen(
    onBack: () -> Unit,
    onMoveAccount: () -> Unit,
    onMoveAtmosphereAccount: () -> Unit = {},
    viewModel: HostingViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    HostingContent(
        state = state,
        onBack = onBack,
        onCheckAgain = viewModel::checkAgain,
        onMoveAccount = onMoveAccount,
        onMoveAtmosphereAccount = onMoveAtmosphereAccount,
    )
}

@Composable
fun HostingContent(
    state: HostingUiState,
    onBack: () -> Unit,
    onCheckAgain: () -> Unit,
    onMoveAccount: () -> Unit = {},
    onMoveAtmosphereAccount: () -> Unit = {},
) {
    val server = state.server
    val showMoveSection = server != null && (state.canMoveAccount || state.canMoveAtmosphereAccount)
    SettingsScaffold(
        title = stringResource(Res.string.hosting_title),
        onBack = onBack,
        secondaryContent =
            if (showMoveSection) {
                {
                    item {
                        SettingsSection(
                            title = stringResource(Res.string.hosting_move_section_title),
                            modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                        ) {
                            Presence(visible = state.canMoveAccount) {
                                SettingsNavigationItem(
                                    title = stringResource(Res.string.move_title),
                                    description = stringResource(Res.string.move_hosting_row_description),
                                    icon = { Icon(Icons.Rounded.CloudUpload, contentDescription = null) },
                                    onClick = onMoveAccount,
                                )
                            }
                            // Shown only when the connected server enables migration and this account has beta access.
                            Presence(visible = state.canMoveAtmosphereAccount) {
                                SettingsNavigationItem(
                                    title = stringResource(Res.string.bluesky_migration_entry_title),
                                    description = stringResource(Res.string.bluesky_migration_entry_description),
                                    icon = { Icon(Icons.Rounded.CloudDownload, contentDescription = null) },
                                    onClick = onMoveAtmosphereAccount,
                                )
                            }
                        }
                    }
                }
            } else {
                null
            },
    ) {
        item {
            Text(
                text = stringResource(Res.string.hosting_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
            )
        }
        if (server == null) {
            item {
                SettingsSummaryCard(modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)) {
                    StatusFact(health = null, check = state.check, onCheckAgain = onCheckAgain)
                }
            }
            return@SettingsScaffold
        }
        item {
            SettingsSummaryCard(
                title = server.displayName ?: server.host,
                modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    SettingsFactRow(
                        icon = Icons.Rounded.Language,
                        title = stringResource(Res.string.hosting_address),
                        text = server.host,
                    )
                    StatusFact(health = state.health, check = state.check, onCheckAgain = onCheckAgain)
                }
            }
        }
    }
}

@Composable
private fun StatusFact(
    health: ServerHealth?,
    check: ServerCheckState,
    onCheckAgain: () -> Unit,
) {
    val displayedHealth = if (check == ServerCheckState.Checking) null else health
    val mark =
        when {
            check == ServerCheckState.Failed -> StatusMark.FAILED
            displayedHealth is ServerHealth.Reachable -> StatusMark.REACHABLE
            displayedHealth == ServerHealth.Unreachable -> StatusMark.UNREACHABLE
            check == ServerCheckState.Checking -> StatusMark.CHECKING
            else -> StatusMark.NOT_CHECKED
        }
    val statusText =
        when {
            check == ServerCheckState.Failed -> {
                stringResource(Res.string.hosting_check_failed)
            }

            displayedHealth == null -> {
                stringResource(if (check == ServerCheckState.Checking) Res.string.hosting_checking else Res.string.hosting_not_checked)
            }

            displayedHealth is ServerHealth.Reachable -> {
                displayedHealth.version?.let { stringResource(Res.string.hosting_connected_version, it) }
                    ?: stringResource(Res.string.hosting_connected)
            }

            else -> {
                stringResource(Res.string.hosting_unreachable)
            }
        }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = PresenceArrangement.spacedBy(Spacing.md),
    ) {
        ContentSwap(targetState = mark, contentAlignment = Alignment.Center, label = "hosting_status_mark") { shownMark ->
            when (shownMark) {
                StatusMark.FAILED, StatusMark.UNREACHABLE -> {
                    Icon(
                        Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(SettingsDefaults.IconSize),
                    )
                }

                StatusMark.CHECKING -> {
                    LoadingIndicator(modifier = Modifier.size(SettingsDefaults.IconSize))
                }

                StatusMark.NOT_CHECKED -> {
                    Icon(
                        Icons.Rounded.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(SettingsDefaults.IconSize),
                    )
                }

                StatusMark.REACHABLE -> {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(SettingsDefaults.IconSize),
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(
                text = stringResource(Res.string.hosting_status),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Presence(
            visible =
                check != ServerCheckState.Checking &&
                    (check == ServerCheckState.Failed || displayedHealth == null || displayedHealth == ServerHealth.Unreachable),
            axis = PresenceAxis.None,
        ) {
            TextButton(
                onClick = onCheckAgain,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(Res.string.hosting_check_again)) }
        }
    }
}

/** The symbol beside the server's status, one per distinct state so a change cross-fades. */
private enum class StatusMark { FAILED, CHECKING, NOT_CHECKED, REACHABLE, UNREACHABLE }

@Preview
@Composable
private fun HostingPreview() {
    HostingContent(
        state =
            HostingUiState(
                server =
                    ConnectedServerInfo(
                        origin = "https://cloud.logdate.app",
                        displayName = "LogDate Cloud",
                        isLogDateCloud = true,
                        publishesIdentityChanges = false,
                    ),
                health = ServerHealth.Reachable("1.4.0"),
            ),
        onBack = {},
        onCheckAgain = {},
    )
}
