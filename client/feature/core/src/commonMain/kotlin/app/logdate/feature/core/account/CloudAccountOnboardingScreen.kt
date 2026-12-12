@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.domain.account.GoogleAuthError
import app.logdate.client.repository.account.AccountCreationRequest
import app.logdate.client.sync.SyncStatus
import app.logdate.feature.core.settings.ui.CustomServerInfoBottomSheet
import app.logdate.feature.core.settings.ui.ServerPreset
import app.logdate.feature.core.settings.ui.ServerValidationState
import app.logdate.feature.core.sync.SyncProgressIndicator
import app.logdate.shared.model.ServerDescriptor
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.FirstLaunchTheme
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.account_adopt_local_data_body
import logdate.client.feature.core.generated.resources.account_adopt_local_data_confirm
import logdate.client.feature.core.generated.resources.account_adopt_local_data_title
import logdate.client.feature.core.generated.resources.custom_server
import logdate.client.feature.core.generated.resources.first_sync_failed
import logdate.client.feature.core.generated.resources.first_sync_partial
import logdate.client.feature.core.generated.resources.first_sync_progress
import logdate.client.feature.core.generated.resources.first_sync_running
import logdate.client.feature.core.generated.resources.first_sync_success
import logdate.client.feature.core.generated.resources.first_sync_timed_out
import logdate.client.feature.core.generated.resources.first_sync_timed_out_progress
import logdate.client.feature.core.generated.resources.google_sign_in_account_conflict
import logdate.client.feature.core.generated.resources.google_sign_in_cancelled
import logdate.client.feature.core.generated.resources.google_sign_in_failed
import logdate.client.feature.core.generated.resources.google_sign_in_network_error
import logdate.client.feature.core.generated.resources.google_sign_in_no_account
import logdate.client.feature.core.generated.resources.google_sign_in_rate_limited
import logdate.client.feature.core.generated.resources.google_sign_in_server_error
import logdate.client.feature.core.generated.resources.google_sign_in_unavailable
import logdate.client.feature.core.generated.resources.logdate_cloud
import logdate.client.feature.core.generated.resources.sign_in_help_body
import logdate.client.feature.core.generated.resources.sign_in_help_title
import logdate.client.ui.generated.resources.common_cancel
import logdate.client.ui.generated.resources.common_dismiss
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

private const val FALLBACK_HANDLE_DOMAIN = "logdate.app"
private const val FALLBACK_PRIVACY_POLICY_URL = "https://logdate.app/privacy"
private const val FALLBACK_TERMS_OF_SERVICE_URL = "https://logdate.app/terms"

/** The blocking first sync shown once an account exists. */
const val CLOUD_ACCOUNT_INITIAL_SYNC_ROOT_TAG = "cloud_account_initial_sync_root"

/** Resolves a semantic [GoogleAuthError] to a localized message string. */
@Composable
private fun googleAuthErrorMessage(error: GoogleAuthError): String =
    stringResource(
        when (error) {
            GoogleAuthError.Cancelled -> Res.string.google_sign_in_cancelled
            GoogleAuthError.NoGoogleAccount -> Res.string.google_sign_in_no_account
            GoogleAuthError.NotConfigured -> Res.string.google_sign_in_unavailable
            GoogleAuthError.InvalidToken -> Res.string.google_sign_in_failed
            GoogleAuthError.AccountLinkConflict -> Res.string.google_sign_in_account_conflict
            GoogleAuthError.RateLimited -> Res.string.google_sign_in_rate_limited
            GoogleAuthError.NetworkError -> Res.string.google_sign_in_network_error
            GoogleAuthError.ServerError -> Res.string.google_sign_in_server_error
            is GoogleAuthError.Unknown -> Res.string.google_sign_in_failed
        },
    )

/**
 * Cloud account onboarding screen reusable from both onboarding and settings.
 *
 * By default the flow starts at [OnboardingStep.Welcome]. Call
 * [CloudAccountOnboardingViewModel.setInitialStep] before this composable
 * renders to skip the welcome pitch (e.g. when entering from settings where
 * the user has already seen a promotional screen).
 *
 * **Side-effects observed via [LaunchedEffect]:**
 * - [CloudAccountOnboardingUiState.isAccountCreated] / [CloudAccountOnboardingUiState.isSignedIn] → calls [onAccountCreated]
 * - [CloudAccountOnboardingUiState.isSkipped] → calls [onSkipOnboarding]
 * - [CloudAccountOnboardingUiState.isExitRequested] → calls [onBack]
 *
 * @param onBack Called when the user navigates back past the entry step.
 */
@Composable
fun CloudAccountOnboardingScreen(
    viewModel: CloudAccountOnboardingViewModel,
    onAccountCreated: () -> Unit,
    onSignedIn: () -> Unit = onAccountCreated,
    onSkipOnboarding: () -> Unit,
    onBack: () -> Unit = {},
    creationOverride: CloudAccountCreationOverride? = null,
    onContinueWithBluesky: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val blueskyAction = availableBlueskyAction(onContinueWithBluesky)
    val uriHandler = LocalUriHandler.current
    val showCustomServerInfo = remember { mutableStateOf(false) }
    val showRecoveryInfo = remember { mutableStateOf(false) }
    val productionDisplayName = stringResource(Res.string.logdate_cloud)
    val customDisplayName = stringResource(Res.string.custom_server)
    val serverPresentation =
        remember(uiState.serverSelectionState, productionDisplayName, customDisplayName) {
            uiState.serverSelectionState.toPresentation(productionDisplayName, customDisplayName)
        }

    if (showCustomServerInfo.value) {
        CustomServerInfoBottomSheet(
            onDismiss = { showCustomServerInfo.value = false },
            onUseCustomServer = {
                viewModel.selectServerPreset(ServerPreset.CUSTOM)
                showCustomServerInfo.value = false
            },
        )
    }

    if (showRecoveryInfo.value) {
        AlertDialog(
            onDismissRequest = { showRecoveryInfo.value = false },
            title = { Text(stringResource(Res.string.sign_in_help_title)) },
            text = { Text(stringResource(Res.string.sign_in_help_body)) },
            confirmButton = {
                TextButton(onClick = { showRecoveryInfo.value = false }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(UiRes.string.common_dismiss))
                }
            },
        )
    }

    // Signing in on a device that has already been written in folds those entries into the
    // account. That is usually exactly what someone wants on a second device, but it is not
    // something to do without saying so.
    uiState.pendingLocalDataAdoption?.let { pendingUsername ->
        AlertDialog(
            onDismissRequest = viewModel::dismissLocalDataAdoption,
            title = { Text(stringResource(Res.string.account_adopt_local_data_title)) },
            text = { Text(stringResource(Res.string.account_adopt_local_data_body)) },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.signInAdoptingLocalData(pendingUsername) },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(Res.string.account_adopt_local_data_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissLocalDataAdoption, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(UiRes.string.common_cancel))
                }
            },
        )
    }

    // Handle completion and exit
    CloudAccountCompletionEffect(
        isSignedIn = uiState.isSignedIn,
        isAccountCreated = uiState.isAccountCreated,
        isSkipped = uiState.isSkipped,
        isExitRequested = uiState.isExitRequested,
        onSignedIn = onSignedIn,
        onAccountCreated = onAccountCreated,
        onSkipped = onSkipOnboarding,
        onBack = onBack,
    )

    // LogDateTheme supplies the background and content colour; this only has to keep the step
    // indicator and progress bar clear of the status bar, which none of these steps did.
    // Every step of the account flow is drawn in LogDate's own look, edge to edge.
    FirstLaunchTheme {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
            ContentSwap(
                targetState = uiState,
                contentKey = { it.currentStep },
                label = "CloudAccountOnboardingStep",
            ) { state ->
                when (state.currentStep) {
                    OnboardingStep.Welcome -> {
                        // The plans are a step of their own, reached from the welcome step and
                        // returning to it, so the welcome step stays about one thing.
                        var seeingPlans by rememberSaveable { mutableStateOf(false) }
                        PlatformBackHandler(enabled = seeingPlans) { seeingPlans = false }
                        ContentSwap(targetState = seeingPlans, label = "WelcomePlans") { plans ->
                            if (plans) {
                                CloudAccountPlansContent(
                                    onDone = { seeingPlans = false },
                                    onBack = { seeingPlans = false },
                                    modifier = modifier,
                                )
                            } else {
                                CloudAccountWelcomeScreen(
                                    onContinue = viewModel::goToNextStep,
                                    onSignIn = viewModel::goToSignIn,
                                    onBack = viewModel::goToPreviousStep,
                                    serverSelectionState = state.serverSelectionState,
                                    isPasskeySupported = state.isPasskeySupported,
                                    errorMessage = state.errorMessage?.let { stringResource(it) },
                                    offer = state.cloudOffer,
                                    onSeePlans = { seeingPlans = true },
                                    modifier = modifier,
                                )
                            }
                        }
                    }

                    OnboardingStep.SignIn -> {
                        val googleAuthError = state.googleAuthError
                        val signInError =
                            state.errorMessage?.let { stringResource(it) }
                                ?: if (googleAuthError != null) googleAuthErrorMessage(googleAuthError) else null
                        CloudAccountSignInScreen(
                            onSignIn = viewModel::signInWithPasskey,
                            onAccountRecovery = { showRecoveryInfo.value = true },
                            onPrivacyPolicy = serverPresentation.privacyPolicyUrl?.let { { uriHandler.openUri(it) } },
                            onTermsOfService = serverPresentation.termsOfServiceUrl?.let { { uriHandler.openUri(it) } },
                            onBack = viewModel::goToPreviousStep,
                            isSigningIn = state.isSigningIn,
                            errorMessage = signInError,
                            onClearError = viewModel::clearError,
                            onContinueWithBluesky = blueskyAction,
                            onSignInWithGoogle =
                                if (state.isGoogleSignInAvailable) viewModel::signInWithGoogle else null,
                            serverHandleDomain = serverPresentation.handleDomain,
                            modifier = modifier,
                        )
                    }

                    OnboardingStep.DisplayName -> {
                        DisplayNameSetupScreen(
                            displayName = state.displayName,
                            onDisplayNameChange = viewModel::updateDisplayName,
                            onContinue = viewModel::goToNextStep,
                            onBack = viewModel::goToPreviousStep,
                            isValid = state.canContinueFromDisplayName,
                            modifier = modifier,
                        )
                    }

                    OnboardingStep.Username -> {
                        val stepCount = if (state.hasProfileDisplayName) 2 else 3
                        // Hosting is a step of its own, reached from the username step and returning
                        // to it once the chosen server has answered.
                        var choosingHosting by rememberSaveable { mutableStateOf(false) }
                        var confirmingHosting by remember { mutableStateOf(false) }
                        val validation = state.serverSelectionState.validationState
                        LaunchedEffect(validation, confirmingHosting) {
                            if (!confirmingHosting) return@LaunchedEffect
                            if (validation is ServerValidationState.Success) choosingHosting = false
                            if (validation !is ServerValidationState.Validating) confirmingHosting = false
                        }
                        PlatformBackHandler(enabled = choosingHosting) { choosingHosting = false }
                        ContentSwap(targetState = choosingHosting, label = "UsernameHosting") { hosting ->
                            if (hosting) {
                                CloudAccountHostingContent(
                                    serverSelectionState = state.serverSelectionState,
                                    onSelectServerPreset = viewModel::selectServerPreset,
                                    onCustomServerUrlChange = viewModel::updateCustomServerUrl,
                                    onShowCustomServerInfo = { showCustomServerInfo.value = true },
                                    onDone = {
                                        confirmingHosting = true
                                        viewModel.confirmHosting()
                                    },
                                    onBack = { choosingHosting = false },
                                    modifier = modifier,
                                    errorMessage = state.errorMessage?.let { stringResource(it) },
                                    isChecking = validation is ServerValidationState.Validating,
                                )
                            } else {
                                UsernameSetupScreen(
                                    username = state.username,
                                    onUsernameChange = viewModel::updateUsername,
                                    onContinue = viewModel::goToNextStep,
                                    onBack = viewModel::goToPreviousStep,
                                    usernameAvailability = state.usernameAvailability,
                                    isValid = state.canContinueFromUsername,
                                    handleDomain = serverPresentation.handleDomain,
                                    stepNumber = stepCount - 1,
                                    stepCount = stepCount,
                                    modifier = modifier,
                                    hostName = serverPresentation.displayName,
                                    onChooseHosting = { choosingHosting = true },
                                )
                            }
                        }
                    }

                    OnboardingStep.PasskeyCreation -> {
                        // The DisplayName step is skipped when onboarding already captured a name, so the
                        // stepper reports the number of steps this user actually sees.
                        val stepCount = if (state.hasProfileDisplayName) 2 else 3
                        PasskeyAccountCreationFinalContent(
                            displayName = state.displayName,
                            username = state.username,
                            onCreateAccount = {
                                if (creationOverride == null) {
                                    viewModel.createAccount()
                                } else {
                                    creationOverride.create(
                                        AccountCreationRequest(
                                            state.username,
                                            state.displayName,
                                            state.bio.takeIf { it.isNotBlank() },
                                        ),
                                    )
                                }
                            },
                            onBack = viewModel::goToPreviousStep,
                            isCreatingAccount = creationOverride?.busy ?: state.isCreatingAccount,
                            errorMessage =
                                if (creationOverride != null) {
                                    creationOverride.error?.let { stringResource(it) }
                                } else {
                                    state.errorMessage?.let { stringResource(it) }
                                },
                            onClearError = creationOverride?.clearError ?: viewModel::clearError,
                            detailsEditable = creationOverride?.detailsEditable ?: true,
                            isPasskeySupported = state.isPasskeySupported,
                            serverDisplayName = serverPresentation.displayName,
                            stepNumber = stepCount,
                            stepCount = stepCount,
                            modifier = modifier,
                            onEditUsername = viewModel::goToPreviousStep,
                            onDisplayNameChange = viewModel::updateDisplayName,
                        )
                    }

                    OnboardingStep.EmailVerification -> {
                        EmailVerificationStep(
                            isVerifying = state.isVerifyingEmail,
                            outcome = state.emailVerificationOutcome,
                            onVerifyClick = viewModel::onVerifyEmailClicked,
                            onSkip = viewModel::onSkipEmailVerification,
                            onContinue = viewModel::goToNextStep,
                            modifier = modifier,
                        )
                    }

                    OnboardingStep.Complete -> {
                        // Stay here until the first sync finishes so the user sees we're actually doing
                        // something; the completion LaunchedEffect above navigates away once isAccountCreated
                        // / isSignedIn flips, which [CloudAccountOnboardingViewModel.performInitialSync] only
                        // sets after sync settles.
                        InitialSyncProgressScreen(
                            status = state.initialSyncStatus,
                            syncStatus = syncStatus,
                            modifier = modifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CloudAccountCompletionEffect(
    isSignedIn: Boolean,
    isAccountCreated: Boolean,
    isSkipped: Boolean,
    isExitRequested: Boolean,
    onSignedIn: () -> Unit,
    onAccountCreated: () -> Unit,
    onSkipped: () -> Unit,
    onBack: () -> Unit,
) {
    LaunchedEffect(isAccountCreated, isSignedIn, isSkipped, isExitRequested) {
        if (isSignedIn) {
            onSignedIn()
        } else if (isAccountCreated) {
            onAccountCreated()
        } else if (isSkipped) {
            onSkipped()
        } else if (isExitRequested) {
            onBack()
        }
    }
}

@Composable
internal fun InitialSyncProgressScreen(
    status: InitialSyncStatus,
    syncStatus: SyncStatus?,
    modifier: Modifier = Modifier,
) {
    // The one screen where a real count matters most: it is shown while several hundred entries
    // upload, and a bare spinner leaves the difference between a moment and an hour unsaid.
    val total = syncStatus?.totalForRun
    val completed = syncStatus?.completedInRun ?: 0

    Column(
        modifier = modifier.testTag(CLOUD_ACCOUNT_INITIAL_SYNC_ROOT_TAG).fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Material 3 Expressive's loading indicator, which morphs through a shape sequence rather
        // than spinning a ring - determinate when there is a real fraction to show. Only the
        // Running status has a fraction worth trusting; other statuses fall back to indeterminate.
        SyncProgressIndicator(
            total = total.takeIf { status == InitialSyncStatus.Running },
            completed = completed,
            modifier = Modifier.size(64.dp),
        )
        Text(
            text =
                when (val message = initialSyncMessageFor(status, total, completed)) {
                    is InitialSyncMessage.Progress -> {
                        stringResource(Res.string.first_sync_progress, message.completed, message.total)
                    }

                    InitialSyncMessage.Running -> {
                        stringResource(Res.string.first_sync_running)
                    }

                    InitialSyncMessage.Success -> {
                        stringResource(Res.string.first_sync_success)
                    }

                    InitialSyncMessage.Partial -> {
                        stringResource(Res.string.first_sync_partial)
                    }

                    is InitialSyncMessage.TimedOut -> {
                        if (message.total != null && message.total > 0) {
                            stringResource(Res.string.first_sync_timed_out_progress, message.completed, message.total)
                        } else {
                            stringResource(Res.string.first_sync_timed_out)
                        }
                    }

                    InitialSyncMessage.Failed -> {
                        stringResource(Res.string.first_sync_failed)
                    }

                    InitialSyncMessage.None -> {
                        ""
                    }
                },
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}

/** What [InitialSyncProgressScreen] should say, decided independently of Compose so it's testable. */
internal sealed class InitialSyncMessage {
    data class Progress(
        val completed: Int,
        val total: Int,
    ) : InitialSyncMessage()

    data object Running : InitialSyncMessage()

    data object Success : InitialSyncMessage()

    data object Partial : InitialSyncMessage()

    /**
     * The blocking onboarding wait gave up, but the run may have gotten partway through before
     * that happened -- when it did, say so instead of falling back to a purely generic message,
     * since "247 of 312 synced, continuing in the background" is far more reassuring than silence
     * about what actually happened.
     */
    data class TimedOut(
        val completed: Int,
        val total: Int?,
    ) : InitialSyncMessage()

    data object Failed : InitialSyncMessage()

    data object None : InitialSyncMessage()
}

internal fun initialSyncMessageFor(
    status: InitialSyncStatus,
    total: Int?,
    completed: Int,
): InitialSyncMessage =
    when (status) {
        InitialSyncStatus.Running -> {
            if (total != null && total > 0) {
                InitialSyncMessage.Progress(completed, total)
            } else {
                InitialSyncMessage.Running
            }
        }

        InitialSyncStatus.Success -> {
            InitialSyncMessage.Success
        }

        InitialSyncStatus.Partial -> {
            InitialSyncMessage.Partial
        }

        InitialSyncStatus.TimedOut -> {
            InitialSyncMessage.TimedOut(completed, total)
        }

        InitialSyncStatus.Failed -> {
            InitialSyncMessage.Failed
        }

        InitialSyncStatus.NotStarted -> {
            InitialSyncMessage.None
        }
    }

private data class ServerPresentation(
    val displayName: String,
    val handleDomain: String,
    val privacyPolicyUrl: String?,
    val termsOfServiceUrl: String?,
)

private fun app.logdate.feature.core.settings.ui.ServerSelectionState.toPresentation(
    productionDisplayName: String,
    customDisplayName: String,
): ServerPresentation {
    val descriptor = activeServerDescriptor
    val isProduction = selectedPreset == ServerPreset.PRODUCTION
    return ServerPresentation(
        displayName = descriptor.displayNameOrFallback(isProduction, productionDisplayName, customDisplayName),
        handleDomain =
            descriptor?.handleDomain ?: if (isProduction) FALLBACK_HANDLE_DOMAIN else "your-server.example.com",
        privacyPolicyUrl = descriptor?.privacyPolicyUrl ?: if (isProduction) FALLBACK_PRIVACY_POLICY_URL else null,
        termsOfServiceUrl = descriptor?.termsOfServiceUrl ?: if (isProduction) FALLBACK_TERMS_OF_SERVICE_URL else null,
    )
}

private fun ServerDescriptor?.displayNameOrFallback(
    isProduction: Boolean,
    productionDisplayName: String,
    customDisplayName: String,
): String = this?.displayName ?: if (isProduction) productionDisplayName else customDisplayName
