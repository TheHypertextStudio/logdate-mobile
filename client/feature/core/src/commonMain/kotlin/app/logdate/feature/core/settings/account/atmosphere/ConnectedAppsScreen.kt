@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.atmosphere

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.repository.account.ConnectedApp
import app.logdate.feature.core.settings.ui.dialogs.DangerConfirmationDialog
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsDestructiveItem
import app.logdate.ui.common.SettingsEntityAvatar
import app.logdate.ui.common.SettingsRow
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.connected_apps_disconnect_a11y
import logdate.client.feature.core.generated.resources.connected_apps_disconnect_action
import logdate.client.feature.core.generated.resources.connected_apps_disconnect_all_action
import logdate.client.feature.core.generated.resources.connected_apps_disconnect_all_description
import logdate.client.feature.core.generated.resources.connected_apps_disconnect_all_dialog_body
import logdate.client.feature.core.generated.resources.connected_apps_disconnect_all_dialog_title
import logdate.client.feature.core.generated.resources.connected_apps_disconnect_dialog_body
import logdate.client.feature.core.generated.resources.connected_apps_disconnect_dialog_title
import logdate.client.feature.core.generated.resources.connected_apps_empty_body
import logdate.client.feature.core.generated.resources.connected_apps_empty_title
import logdate.client.feature.core.generated.resources.connected_apps_granted_date
import logdate.client.feature.core.generated.resources.connected_apps_load_failed
import logdate.client.feature.core.generated.resources.connected_apps_retry
import logdate.client.feature.core.generated.resources.connected_apps_session_count
import logdate.client.feature.core.generated.resources.connected_apps_title
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Manages third-party Atmosphere apps connected to the account and surfaces apps to explore. */
@Composable
fun ConnectedAppsScreen(
    onBack: () -> Unit,
    viewModel: AtmosphereIdentityViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = remember(viewModel, onBack) { viewModel.actions(onBack) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.feedback) {
        val feedback = state.feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(feedback.message())
        actions.onDismissFeedback()
    }

    ConnectedAppsContent(
        state = state,
        actions = actions,
        snackbarHostState = snackbarHostState,
    )
}

/** Stateless presentation of Connected apps and Discover Atmosphere apps. */
@Composable
fun ConnectedAppsContent(
    state: AtmosphereIdentityUiState,
    actions: AtmosphereIdentityActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    foldableLayoutInfo: FoldableLayoutInfo = rememberFoldableLayoutInfo(),
) {
    var pendingRevokeApp by remember { mutableStateOf<ConnectedApp?>(null) }
    var confirmRevokeAll by remember { mutableStateOf(false) }

    val loadedApps = (state.connectedApps as? ConnectedAppsSectionState.Loaded)?.apps.orEmpty()
    val discoverApps = filterDiscoverApps(loadedApps)
    val title = stringResource(Res.string.connected_apps_title)

    SettingsScaffold(
        title = title,
        onBack = actions.onBack,
        snackbarHostState = snackbarHostState,
        foldableLayoutInfo = foldableLayoutInfo,
        modifier = modifier,
        secondaryContent =
            if (discoverApps.isNotEmpty()) {
                {
                    item(key = "discover_apps") {
                        DiscoverAtmosphereSection(
                            apps = discoverApps,
                            modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                        )
                    }
                }
            } else {
                null
            },
    ) {
        item(key = "connected_apps_body") {
            ConnectedAppsPaneContent(
                state = state,
                actions = actions,
                onRequestRevoke = { pendingRevokeApp = it },
                onRequestRevokeAll = { confirmRevokeAll = true },
            )
        }
    }

    val appToRevoke = pendingRevokeApp
    if (appToRevoke != null) {
        DangerConfirmationDialog(
            onDismissRequest = { pendingRevokeApp = null },
            onConfirmation = {
                pendingRevokeApp = null
                actions.onRevokeApp(appToRevoke)
            },
            title = stringResource(Res.string.connected_apps_disconnect_dialog_title, appToRevoke.clientName),
            message = stringResource(Res.string.connected_apps_disconnect_dialog_body, appToRevoke.clientName),
            confirmButtonText = stringResource(Res.string.connected_apps_disconnect_action),
            icon = Icons.Rounded.LinkOff,
        )
    }

    if (confirmRevokeAll) {
        DangerConfirmationDialog(
            onDismissRequest = { confirmRevokeAll = false },
            onConfirmation = {
                confirmRevokeAll = false
                actions.onRevokeAllApps()
            },
            title = stringResource(Res.string.connected_apps_disconnect_all_dialog_title),
            message = stringResource(Res.string.connected_apps_disconnect_all_dialog_body),
            confirmButtonText = stringResource(Res.string.connected_apps_disconnect_all_action),
            icon = Icons.Rounded.WarningAmber,
        )
    }
}

@Composable
private fun ConnectedAppsPaneContent(
    state: AtmosphereIdentityUiState,
    actions: AtmosphereIdentityActions,
    onRequestRevoke: (ConnectedApp) -> Unit,
    onRequestRevokeAll: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = PresenceArrangement.spacedBy(SettingsDefaults.SectionSpacing),
    ) {
        Presence(visible = !state.hasLoaded && state.activeAction == AtmosphereAction.Loading) {
            Box(modifier = Modifier.fillMaxWidth().padding(Spacing.xl), contentAlignment = Alignment.Center) {
                LoadingIndicator(Modifier.loadingDescription())
            }
        }

        Presence(visible = state.hasLoaded || state.activeAction != AtmosphereAction.Loading) {
            ContentSwap(
                targetState = state.connectedApps,
                contentKey = { it::class },
                label = "connected_apps_state",
            ) { appsSection ->
                when (appsSection) {
                    ConnectedAppsSectionState.Hidden -> {}

                    ConnectedAppsSectionState.Failed -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                            verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
                        ) {
                            Text(
                                text = stringResource(Res.string.connected_apps_load_failed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            MaterialContainer {
                                SimpleSettingsItem(
                                    title = stringResource(Res.string.connected_apps_retry),
                                    description = null,
                                    leadingContent = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                    onClick = actions.onRefresh,
                                    enabled = state.activeAction == AtmosphereAction.Idle,
                                    action = {},
                                )
                            }
                        }
                    }

                    is ConnectedAppsSectionState.Loaded -> {
                        ContentSwap(
                            targetState = appsSection.apps.isEmpty(),
                            label = "connected_apps_empty_toggle",
                        ) { isEmpty ->
                            if (isEmpty) {
                                ConnectedAppsEmptyState(
                                    modifier =
                                        Modifier.padding(
                                            horizontal = SettingsDefaults.ContentHorizontalPadding,
                                            vertical = Spacing.md,
                                        ),
                                )
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                                    verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
                                ) {
                                    // Direct rows without duplicating the page title in a section heading.
                                    MaterialContainer {
                                        appsSection.apps.forEach { app ->
                                            ConnectedAppRow(
                                                app = app,
                                                isRevoking = state.activeAction == AtmosphereAction.RevokingApp(app.clientId),
                                                enabled = state.activeAction == AtmosphereAction.Idle,
                                                onDisconnect = { onRequestRevoke(app) },
                                            )
                                        }
                                    }
                                    Presence(visible = appsSection.apps.size >= 2) {
                                        val isRevokingAll = state.activeAction == AtmosphereAction.RevokingAllApps
                                        MaterialContainer {
                                            SettingsDestructiveItem(
                                                title = stringResource(Res.string.connected_apps_disconnect_all_action),
                                                description = stringResource(Res.string.connected_apps_disconnect_all_description),
                                                icon = {
                                                    ContentSwap(
                                                        targetState = isRevokingAll,
                                                        contentAlignment = Alignment.Center,
                                                        label = "disconnect_all_apps_icon",
                                                    ) { revoking ->
                                                        if (revoking) {
                                                            LoadingIndicator(
                                                                modifier = Modifier.size(SettingsDefaults.IconSize).loadingDescription(),
                                                            )
                                                        } else {
                                                            Icon(Icons.Rounded.WarningAmber, contentDescription = null)
                                                        }
                                                    }
                                                },
                                                enabled = state.activeAction == AtmosphereAction.Idle,
                                                onClick = onRequestRevokeAll,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectedAppsEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        SettingsEntityAvatar(
            label = "",
            size = SettingsDefaults.HeroAvatarSize,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = MaterialShapes.Cookie9Sided.toShape(),
            imageContent = {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(SettingsDefaults.IconSize),
                )
            },
        )
        Text(
            text = stringResource(Res.string.connected_apps_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.headingText().padding(top = Spacing.xs),
        )
        Text(
            text = stringResource(Res.string.connected_apps_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ConnectedAppRow(
    app: ConnectedApp,
    isRevoking: Boolean,
    enabled: Boolean,
    onDisconnect: () -> Unit,
) {
    val disconnectLabel = stringResource(Res.string.connected_apps_disconnect_a11y, app.clientName)
    val readableScopes = formatAtmosphereScopes(app.scope)
    val granted = stringResource(Res.string.connected_apps_granted_date, formatReadableDate(app.grantedAt))
    val metadata =
        if (app.sessionCount > 1) {
            val sessions = pluralStringResource(Res.plurals.connected_apps_session_count, app.sessionCount, app.sessionCount)
            "$granted, $sessions"
        } else {
            granted
        }
    val logoUrl = app.clientLogoUri?.takeIf(String::isNotBlank)

    SettingsRow(
        leadingContent = {
            SettingsEntityAvatar(
                label = app.clientName,
                size = SettingsDefaults.IconBadgeSize,
                containerColor = appTonalColor(app.clientName),
                shape = if (logoUrl != null) MaterialTheme.shapes.medium else MaterialShapes.Cookie9Sided.toShape(),
                imageContent =
                    logoUrl?.let { url ->
                        {
                            val request =
                                ImageRequest
                                    .Builder(LocalPlatformContext.current)
                                    .data(url)
                                    .crossfade(true)
                                    .build()
                            AsyncImage(
                                model = request,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    },
            )
        },
        headlineContent = { Text(app.clientName) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(readableScopes)
                Text(metadata)
            }
        },
        trailingContent = {
            ContentSwap(targetState = isRevoking, contentAlignment = Alignment.Center, label = "revoke_app_trailing") { revoking ->
                if (revoking) {
                    LoadingIndicator(modifier = Modifier.size(SettingsDefaults.IconSize).loadingDescription())
                } else {
                    IconButton(
                        onClick = onDisconnect,
                        enabled = enabled,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            Icons.Rounded.LinkOff,
                            contentDescription = disconnectLabel,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
    )
}
