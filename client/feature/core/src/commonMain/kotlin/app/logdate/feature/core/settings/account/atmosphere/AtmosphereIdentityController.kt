package app.logdate.feature.core.settings.account.atmosphere

import app.logdate.client.repository.account.AppPasswordCreateResult
import app.logdate.client.repository.account.AppPasswordReviewResult
import app.logdate.client.repository.account.AppPasswordSummary
import app.logdate.client.repository.account.AppPasswordsResult
import app.logdate.client.repository.account.AtmosphereIdentityRepository
import app.logdate.client.repository.account.AtmospherePasskeyConfirmer
import app.logdate.client.repository.account.ConnectedApp
import app.logdate.client.repository.account.ConnectedAppsResult
import app.logdate.client.repository.account.PublicationConfirmResult
import app.logdate.client.repository.account.PublicationReviewResult
import app.logdate.client.repository.account.PublicationState
import app.logdate.client.repository.account.PublicationStatusResult
import app.logdate.shared.model.PasskeyAuthenticationOptions
import app.logdate.shared.model.PasskeyAuthenticationResponse
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates opt-in `did:plc` publication, connected Atmosphere OAuth apps, and one-time app
 * passwords. Generated secrets live strictly in memory until dismissed or cleared.
 */
class AtmosphereIdentityController(
    private val repository: AtmosphereIdentityRepository,
    private val passkeyConfirmer: AtmospherePasskeyConfirmer,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(AtmosphereIdentityUiState())
    val state: StateFlow<AtmosphereIdentityUiState> = _state.asStateFlow()

    fun refresh() {
        if (_state.value.activeAction == AtmosphereAction.Loading) return
        _state.update { it.copy(activeAction = AtmosphereAction.Loading) }
        scope.launch {
            val (publication, apps) =
                coroutineScope {
                    val pubDeferred = async { repository.getPublicationStatus() }
                    val appsDeferred = async { repository.listConnectedApps() }
                    pubDeferred.await() to appsDeferred.await()
                }
            val pubSection = publication.toPublicationSection()
            val appsSection = apps.toConnectedAppsSection()
            val passwordsSection =
                if ((pubSection as? PublicationSectionState.Loaded)?.state == PublicationState.PUBLIC) {
                    loadAppPasswordsSection()
                } else {
                    AppPasswordsSectionState.Hidden
                }
            _state.update {
                it.copy(
                    publication = pubSection,
                    connectedApps = appsSection,
                    appPasswords = passwordsSection,
                    activeAction = AtmosphereAction.Idle,
                    hasLoaded = true,
                )
            }
        }
    }

    private fun Result<PublicationStatusResult>.toPublicationSection(): PublicationSectionState =
        fold(
            onSuccess = { result ->
                when (result) {
                    PublicationStatusResult.Unavailable -> {
                        PublicationSectionState.Hidden
                    }

                    is PublicationStatusResult.Available -> {
                        PublicationSectionState.Loaded(
                            result.status.username,
                            result.status.state,
                        )
                    }
                }
            },
            onFailure = { error ->
                if (error is CancellationException) throw error
                Napier.w("Could not load identity publication status", error)
                PublicationSectionState.Failed
            },
        )

    private fun Result<ConnectedAppsResult>.toConnectedAppsSection(): ConnectedAppsSectionState =
        fold(
            onSuccess = { result ->
                when (result) {
                    ConnectedAppsResult.Unavailable -> ConnectedAppsSectionState.Hidden
                    is ConnectedAppsResult.Available -> ConnectedAppsSectionState.Loaded(result.apps)
                }
            },
            onFailure = { error ->
                if (error is CancellationException) throw error
                Napier.w("Could not load connected Atmosphere apps", error)
                ConnectedAppsSectionState.Failed
            },
        )

    fun beginPublicationReview() {
        if (_state.value.isBusy) return
        _state.update { it.copy(activeAction = AtmosphereAction.ReviewingPublication, feedback = null) }
        scope.launch {
            repository
                .beginPublicationReview()
                .fold(
                    onSuccess = { result ->
                        when (result) {
                            PublicationReviewResult.Unavailable -> {
                                _state.update {
                                    it.copy(
                                        publication = PublicationSectionState.Hidden,
                                        activeAction = AtmosphereAction.Idle,
                                    )
                                }
                            }

                            is PublicationReviewResult.Ready -> {
                                _state.update {
                                    it.copy(
                                        pendingPublicationReview = result.prompt,
                                        activeAction = AtmosphereAction.Idle,
                                    )
                                }
                            }
                        }
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        Napier.w("Could not start identity publication review", error)
                        _state.update {
                            it.copy(
                                activeAction = AtmosphereAction.Idle,
                                feedback = AtmosphereFeedback.ActionFailed,
                            )
                        }
                    },
                )
        }
    }

    fun confirmPublication() {
        val prompt = _state.value.pendingPublicationReview ?: return
        if (_state.value.isBusy) return
        _state.update { it.copy(activeAction = AtmosphereAction.ConfirmingPublication, feedback = null) }
        scope.launch {
            val assertion =
                passkeyConfirmer
                    .confirm(prompt.passkey)
                    .getOrElse { error ->
                        if (error is CancellationException) throw error
                        Napier.w("Passkey confirmation for identity publication did not finish", error)
                        finishWithFeedback(AtmosphereFeedback.PasskeyFailed)
                        return@launch
                    }
            repository
                .confirmPublication(
                    reviewId = prompt.reviewId,
                    challenge = prompt.passkey.challenge,
                    credential = assertion,
                ).fold(
                    onSuccess = { result -> applyPublicationConfirmResult(prompt.username, result) },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        Napier.w("Could not confirm identity publication", error)
                        finishWithFeedback(AtmosphereFeedback.ActionFailed)
                    },
                )
        }
    }

    private fun applyPublicationConfirmResult(
        username: String,
        result: PublicationConfirmResult,
    ) {
        when (result) {
            PublicationConfirmResult.Pending -> {
                _state.update { current ->
                    val updatedPub =
                        (current.publication as? PublicationSectionState.Loaded)
                            ?.copy(state = PublicationState.PENDING)
                            ?: PublicationSectionState.Loaded(username, PublicationState.PENDING)
                    current.copy(
                        publication = updatedPub,
                        pendingPublicationReview = null,
                        activeAction = AtmosphereAction.Idle,
                        feedback = AtmosphereFeedback.PublicationPending,
                    )
                }
            }

            PublicationConfirmResult.ConfirmationFailed -> {
                _state.update {
                    it.copy(
                        pendingPublicationReview = null,
                        activeAction = AtmosphereAction.Idle,
                        feedback = AtmosphereFeedback.PublicationFailed,
                    )
                }
            }

            PublicationConfirmResult.Unavailable -> {
                _state.update {
                    it.copy(
                        publication = PublicationSectionState.Hidden,
                        pendingPublicationReview = null,
                        activeAction = AtmosphereAction.Idle,
                    )
                }
            }
        }
    }

    fun dismissPublicationReview() {
        _state.update { it.copy(pendingPublicationReview = null) }
    }

    fun revokeApp(app: ConnectedApp) {
        if (_state.value.isBusy) return
        _state.update { it.copy(activeAction = AtmosphereAction.RevokingApp(app.clientId), feedback = null) }
        scope.launch {
            repository
                .revokeConnectedApp(app.clientId)
                .fold(
                    onSuccess = {
                        _state.update { current ->
                            val updatedApps =
                                (current.connectedApps as? ConnectedAppsSectionState.Loaded)
                                    ?.let { loaded ->
                                        ConnectedAppsSectionState.Loaded(loaded.apps.filterNot { it.clientId == app.clientId })
                                    } ?: current.connectedApps
                            current.copy(
                                connectedApps = updatedApps,
                                activeAction = AtmosphereAction.Idle,
                                feedback = AtmosphereFeedback.AppDisconnected(app.clientName),
                            )
                        }
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        Napier.w("Could not disconnect app ${app.clientId}", error)
                        _state.update {
                            it.copy(
                                activeAction = AtmosphereAction.Idle,
                                feedback = AtmosphereFeedback.ActionFailed,
                            )
                        }
                    },
                )
        }
    }

    fun revokeAllApps() {
        if (_state.value.isBusy) return
        _state.update { it.copy(activeAction = AtmosphereAction.RevokingAllApps, feedback = null) }
        scope.launch {
            repository
                .revokeAllConnectedApps()
                .fold(
                    onSuccess = {
                        _state.update { current ->
                            val updatedApps =
                                if (current.connectedApps is ConnectedAppsSectionState.Loaded) {
                                    ConnectedAppsSectionState.Loaded(emptyList())
                                } else {
                                    current.connectedApps
                                }
                            current.copy(
                                connectedApps = updatedApps,
                                activeAction = AtmosphereAction.Idle,
                                feedback = AtmosphereFeedback.AllAppsDisconnected,
                            )
                        }
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        Napier.w("Could not disconnect all connected apps", error)
                        _state.update {
                            it.copy(
                                activeAction = AtmosphereAction.Idle,
                                feedback = AtmosphereFeedback.ActionFailed,
                            )
                        }
                    },
                )
        }
    }

    fun createAppPassword(rawName: String) {
        val name = rawName.trim()
        if (name.isEmpty()) {
            _state.update { it.copy(feedback = AtmosphereFeedback.AppPasswordNameRequired) }
            return
        }
        if (_state.value.isBusy) return
        _state.update { it.copy(activeAction = AtmosphereAction.CreatingAppPassword, feedback = null) }
        scope.launch {
            val options = requestAppPasswordOptions(name) ?: return@launch
            val assertion =
                passkeyConfirmer
                    .confirm(options)
                    .getOrElse { error ->
                        if (error is CancellationException) throw error
                        Napier.w("Passkey confirmation for app password did not finish", error)
                        finishWithFeedback(AtmosphereFeedback.PasskeyFailed)
                        return@launch
                    }
            submitAppPassword(name = name, challenge = options.challenge, assertion = assertion)
        }
    }

    private suspend fun requestAppPasswordOptions(name: String): PasskeyAuthenticationOptions? {
        val review =
            repository.beginAppPasswordReview(name).getOrElse { error ->
                if (error is CancellationException) throw error
                Napier.w("Could not begin app password review", error)
                finishWithFeedback(AtmosphereFeedback.ActionFailed)
                return null
            }
        return when (review) {
            AppPasswordReviewResult.Unavailable -> {
                _state.update { it.copy(appPasswords = AppPasswordsSectionState.Hidden, activeAction = AtmosphereAction.Idle) }
                null
            }

            is AppPasswordReviewResult.Ready -> {
                review.options
            }
        }
    }

    private suspend fun submitAppPassword(
        name: String,
        challenge: String,
        assertion: PasskeyAuthenticationResponse,
    ) {
        repository
            .createAppPassword(name = name, challenge = challenge, credential = assertion)
            .fold(
                onSuccess = { result ->
                    when (result) {
                        AppPasswordCreateResult.Unavailable -> {
                            _state.update { it.copy(appPasswords = AppPasswordsSectionState.Hidden, activeAction = AtmosphereAction.Idle) }
                        }

                        is AppPasswordCreateResult.Created -> {
                            val refreshed = loadAppPasswordsSection()
                            _state.update {
                                it.copy(
                                    appPasswords = refreshed,
                                    oneTimeAppPassword = OneTimeAppPassword(name = name, password = result.secret.password),
                                    activeAction = AtmosphereAction.Idle,
                                )
                            }
                        }
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    // Never log exception details that could include serialized response bodies.
                    Napier.w("Could not create app password")
                    finishWithFeedback(AtmosphereFeedback.ActionFailed)
                },
            )
    }

    private fun finishWithFeedback(feedback: AtmosphereFeedback) {
        _state.update { it.copy(activeAction = AtmosphereAction.Idle, feedback = feedback) }
    }

    fun dismissOneTimePassword() {
        _state.update { it.copy(oneTimeAppPassword = null) }
    }

    fun revokeAppPassword(summary: AppPasswordSummary) {
        if (_state.value.isBusy) return
        _state.update { it.copy(activeAction = AtmosphereAction.RevokingAppPassword(summary.id), feedback = null) }
        scope.launch {
            repository
                .revokeAppPassword(summary.id)
                .fold(
                    onSuccess = {
                        _state.update { current ->
                            val updatedPasswords =
                                (current.appPasswords as? AppPasswordsSectionState.Loaded)
                                    ?.let { loaded ->
                                        AppPasswordsSectionState.Loaded(loaded.passwords.filterNot { it.id == summary.id })
                                    } ?: current.appPasswords
                            current.copy(
                                appPasswords = updatedPasswords,
                                activeAction = AtmosphereAction.Idle,
                                feedback = AtmosphereFeedback.AppPasswordRevoked(summary.name),
                            )
                        }
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        Napier.w("Could not revoke app password ${summary.id}", error)
                        _state.update {
                            it.copy(
                                activeAction = AtmosphereAction.Idle,
                                feedback = AtmosphereFeedback.ActionFailed,
                            )
                        }
                    },
                )
        }
    }

    fun dismissFeedback() {
        _state.update { it.copy(feedback = null) }
    }

    /** Clears any in-memory one-time password immediately (e.g. on ViewModel disposal). */
    fun clearSensitiveState() {
        _state.update { it.copy(oneTimeAppPassword = null, pendingPublicationReview = null) }
    }

    fun actions(onBack: () -> Unit = {}): AtmosphereIdentityActions =
        AtmosphereIdentityActions(
            onBack = onBack,
            onRefresh = ::refresh,
            onBeginPublicationReview = ::beginPublicationReview,
            onConfirmPublication = ::confirmPublication,
            onDismissPublicationReview = ::dismissPublicationReview,
            onRevokeApp = ::revokeApp,
            onRevokeAllApps = ::revokeAllApps,
            onCreateAppPassword = ::createAppPassword,
            onDismissOneTimePassword = ::dismissOneTimePassword,
            onRevokeAppPassword = ::revokeAppPassword,
            onDismissFeedback = ::dismissFeedback,
        )

    private suspend fun loadAppPasswordsSection(): AppPasswordsSectionState =
        repository
            .listAppPasswords()
            .fold(
                onSuccess = { result ->
                    when (result) {
                        AppPasswordsResult.Unavailable -> AppPasswordsSectionState.Hidden
                        is AppPasswordsResult.Available -> AppPasswordsSectionState.Loaded(result.passwords)
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    Napier.w("Could not load app passwords", error)
                    AppPasswordsSectionState.Failed
                },
            )
}
