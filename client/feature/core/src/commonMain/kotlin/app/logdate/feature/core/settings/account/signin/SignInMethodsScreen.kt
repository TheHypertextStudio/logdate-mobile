@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.signin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.logdate.client.repository.account.LinkedSignInProvider
import app.logdate.feature.core.settings.ui.dialogs.DangerConfirmationDialog
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.datetime.LocalDate
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.sign_in_methods_intro
import logdate.client.feature.core.generated.resources.sign_in_methods_linked_section
import logdate.client.feature.core.generated.resources.sign_in_methods_load_again
import logdate.client.feature.core.generated.resources.sign_in_methods_load_failed_offline
import logdate.client.feature.core.generated.resources.sign_in_methods_load_failed_server
import logdate.client.feature.core.generated.resources.sign_in_methods_load_failed_signed_out
import logdate.client.feature.core.generated.resources.sign_in_methods_load_failed_title
import logdate.client.feature.core.generated.resources.sign_in_methods_passkey_added
import logdate.client.feature.core.generated.resources.sign_in_methods_passkey_added_for
import logdate.client.feature.core.generated.resources.sign_in_methods_passkey_removed
import logdate.client.feature.core.generated.resources.sign_in_methods_passkeys_section
import logdate.client.feature.core.generated.resources.sign_in_methods_refreshing
import logdate.client.feature.core.generated.resources.sign_in_methods_remove_message
import logdate.client.feature.core.generated.resources.sign_in_methods_remove_named_title
import logdate.client.feature.core.generated.resources.sign_in_methods_remove_title
import logdate.client.feature.core.generated.resources.sign_in_methods_title
import logdate.client.ui.generated.resources.common_remove
import logdate.client.ui.generated.resources.common_retry
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import logdate.client.ui.generated.resources.Res as UiRes

/** Lists the ways a person signs in to their account and lets them add or remove passkeys. */
@Composable
fun SignInMethodsScreen(
    onBack: () -> Unit,
    viewModel: SignInMethodsViewModel = koinViewModel(),
    appPasswordsContent: (@Composable () -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val connectionSection = LocalAccountConnectionProvider.current?.invoke()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, snackbarHostState, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.notices.collect { notices ->
                val notice = notices.firstOrNull() ?: return@collect
                snackbarHostState.showSnackbar(notice.event.message())
                currentCoroutineContext().ensureActive()
                viewModel.acknowledgeNotice(notice.id)
            }
        }
    }
    SignInMethodsContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onRetry = viewModel::refresh,
        onAddPasskey = viewModel::addPasskey,
        onRemovePasskey = viewModel::removePasskey,
        connectionSection = connectionSection,
        appPasswordsContent = appPasswordsContent,
    )
}

@Composable
fun SignInMethodsContent(
    state: SignInMethodsUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onAddPasskey: () -> Unit,
    onRemovePasskey: (credentialId: String) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    connectionSection: AccountConnectionSection? = null,
    appPasswordsContent: (@Composable () -> Unit)? = null,
) {
    var pendingRemoval by remember { mutableStateOf<PasskeyRow?>(null) }
    LaunchedEffect(state) {
        val loaded = state as? SignInMethodsUiState.Loaded
        if (loaded == null || loaded.isBusy || loaded.passkeys.none { it.credentialId == pendingRemoval?.credentialId && it.canRemove }) {
            pendingRemoval = null
        }
    }
    SettingsScaffold(
        title = stringResource(Res.string.sign_in_methods_title),
        onBack = onBack,
        snackbarHostState = snackbarHostState,
    ) {
        when (state) {
            SignInMethodsUiState.Loading -> {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(Spacing.xl), contentAlignment = Alignment.Center) {
                        LoadingIndicator(Modifier.loadingDescription())
                    }
                }
            }

            SignInMethodsUiState.NotLoaded -> {
                item {
                    FilledTonalButton(
                        onClick = onRetry,
                        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(Res.string.sign_in_methods_load_again)) }
                }
            }

            is SignInMethodsUiState.Failed -> {
                item { LoadFailed(reason = state.reason, onRetry = onRetry) }
            }

            is SignInMethodsUiState.Loaded -> {
                when (val refresh = state.refresh) {
                    SignInMethodsRefreshState.Running -> {
                        item {
                            Row(
                                modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LoadingIndicator(modifier = Modifier.size(Spacing.lg))
                                Text(stringResource(Res.string.sign_in_methods_refreshing), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    is SignInMethodsRefreshState.Failed -> {
                        item { LoadFailed(refresh.reason, onRetry) }
                    }

                    SignInMethodsRefreshState.Idle -> {}
                }
                item {
                    Text(
                        text = stringResource(Res.string.sign_in_methods_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                    )
                }
                item {
                    SettingsSection(
                        title = stringResource(Res.string.sign_in_methods_passkeys_section),
                        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                    ) {
                        state.passkeys.forEach { passkey ->
                            PasskeyItem(
                                passkey = passkey,
                                isRemoving = state.removingCredentialId == passkey.credentialId,
                                enabled = !state.isBusy,
                                failure =
                                    (state.removal as? PasskeyRemovalState.Failed)
                                        ?.takeIf { it.credentialId == passkey.credentialId }
                                        ?.reason,
                                onRemove = { pendingRemoval = passkey },
                            )
                        }
                        Presence(visible = state.canAddPasskey) {
                            AddPasskeyItem(
                                isAdding = state.isAddingPasskey,
                                enabled = !state.isBusy,
                                failure = (state.add as? AddPasskeyState.Failed)?.reason,
                                onClick = onAddPasskey,
                            )
                        }
                    }
                }
                if (state.linkedProviders.isNotEmpty()) {
                    item {
                        SettingsSummaryCard(
                            title = stringResource(Res.string.sign_in_methods_linked_section),
                            modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                state.linkedProviders.forEach { provider -> LinkedProviderFact(provider) }
                            }
                        }
                    }
                }
                if (appPasswordsContent != null) {
                    item { appPasswordsContent() }
                }
                if (connectionSection != null) {
                    item { connectionSection() }
                }
            }
        }
    }
    pendingRemoval?.let { passkey ->
        DangerConfirmationDialog(
            onDismissRequest = { pendingRemoval = null },
            onConfirmation = {
                pendingRemoval = null
                onRemovePasskey(passkey.credentialId)
            },
            title =
                passkey.deviceName?.let { stringResource(Res.string.sign_in_methods_remove_named_title, it) }
                    ?: stringResource(Res.string.sign_in_methods_remove_title),
            message = stringResource(Res.string.sign_in_methods_remove_message),
            confirmButtonText = stringResource(UiRes.string.common_remove),
        )
    }
}

@Composable
private fun LoadFailed(
    reason: SignInMethodsLoadError,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsDefaults.ContentHorizontalPadding, vertical = Spacing.xl),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
    ) {
        Text(
            stringResource(Res.string.sign_in_methods_load_failed_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.headingText(),
        )
        Text(
            text =
                stringResource(
                    when (reason) {
                        SignInMethodsLoadError.NOT_SIGNED_IN -> Res.string.sign_in_methods_load_failed_signed_out
                        SignInMethodsLoadError.OFFLINE -> Res.string.sign_in_methods_load_failed_offline
                        SignInMethodsLoadError.SERVER -> Res.string.sign_in_methods_load_failed_server
                    },
                ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Presence(visible = reason != SignInMethodsLoadError.NOT_SIGNED_IN) {
            FilledTonalButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text(stringResource(UiRes.string.common_retry)) }
        }
    }
}

private suspend fun SignInMethodsEvent.message(): String =
    when (this) {
        is SignInMethodsEvent.PasskeyAdded -> {
            deviceName?.let { getString(Res.string.sign_in_methods_passkey_added_for, it) }
                ?: getString(Res.string.sign_in_methods_passkey_added)
        }

        SignInMethodsEvent.PasskeyRemoved -> {
            getString(Res.string.sign_in_methods_passkey_removed)
        }
    }

@Preview
@Composable
private fun SignInMethodsPreview() {
    SignInMethodsContent(
        state =
            SignInMethodsUiState.Loaded(
                passkeys =
                    listOf(
                        PasskeyRow("a", "Pixel 9", LocalDate(2026, 9, 3), LocalDate(2026, 9, 22), canRemove = true),
                        PasskeyRow("b", null, LocalDate(2026, 3, 12), null, canRemove = true),
                    ),
                linkedProviders = listOf(LinkedProviderRow(LinkedSignInProvider.Kind.GOOGLE, "alice@example.com", null)),
                canAddPasskey = true,
            ),
        onBack = {},
        onRetry = {},
        onAddPasskey = {},
        onRemovePasskey = {},
    )
}
