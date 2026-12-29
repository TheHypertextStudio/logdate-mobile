package app.logdate.feature.core.settings.account.recovery

import app.logdate.client.repository.account.AccountHostedPlcOperation
import app.logdate.client.repository.account.AccountIdentityRepository
import app.logdate.client.repository.account.IdentityRecoveryException
import app.logdate.client.repository.account.IdentityRecoveryFailure
import app.logdate.feature.core.settings.account.ConnectedServer
import app.logdate.feature.core.settings.account.ConnectedServerInfo
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Which account identity custody actions the connected server supports.
 *
 * Each capability maps directly to server-advertised protocol features so clients never offer
 * an operation that the connected server refuses.
 */
data class IdentityCustodyCapabilities(
    val canExportKey: Boolean = false,
    val canRotateKey: Boolean = false,
    val canRecoverAccountKey: Boolean = false,
    val canViewChangeHistory: Boolean = false,
) {
    val hasAny: Boolean
        get() = canExportKey || canRotateKey || canRecoverAccountKey || canViewChangeHistory

    companion object {
        fun from(
            server: ConnectedServerInfo,
            featureEnabled: Boolean = true,
        ): IdentityCustodyCapabilities {
            if (!featureEnabled) return IdentityCustodyCapabilities()
            val supportsCustody = server.publishesIdentityChanges || server.supportsRecoveryKeys
            return IdentityCustodyCapabilities(
                canExportKey = supportsCustody,
                canRotateKey = server.publishesIdentityChanges,
                canRecoverAccountKey = server.supportsRecoveryKeys,
                canViewChangeHistory = supportsCustody,
            )
        }
    }
}

/** Which custody action is currently running. */
enum class IdentityCustodyAction {
    IDLE,
    EXPORTING,
    ROTATING,
    RECOVERING,
    LOADING_HISTORY,
}

/** Which custody operation produced an error. */
enum class CustodyOperationKind {
    EXPORT,
    ROTATE,
    RECOVER,
    HISTORY,
}

/** State of the account's identity change history list. */
sealed interface IdentityChangeHistoryState {
    data object NotLoaded : IdentityChangeHistoryState

    data object Loading : IdentityChangeHistoryState

    data class Loaded(
        val entries: List<AccountHostedPlcOperation>,
    ) : IdentityChangeHistoryState

    data object Failed : IdentityChangeHistoryState
}

/** User-visible outcome from the latest custody action. */
sealed interface IdentityCustodyFeedback {
    data object KeyExported : IdentityCustodyFeedback

    data object KeyRotated : IdentityCustodyFeedback

    data object KeyRecovered : IdentityCustodyFeedback

    data object PhraseMissing : IdentityCustodyFeedback

    data object PassphraseRequired : IdentityCustodyFeedback

    data class RecoveryFailed(
        val failure: IdentityRecoveryFailure,
    ) : IdentityCustodyFeedback

    data class OperationFailed(
        val operation: CustodyOperationKind,
    ) : IdentityCustodyFeedback
}

/** What Account and Recovery settings show for identity custody controls. */
sealed interface IdentityCustodyUiState {
    /** Nothing is offered because the server does not advertise custody protocol features. */
    data object Unavailable : IdentityCustodyUiState

    data class Available(
        val capabilities: IdentityCustodyCapabilities,
        val activeAction: IdentityCustodyAction = IdentityCustodyAction.IDLE,
        val history: IdentityChangeHistoryState = IdentityChangeHistoryState.NotLoaded,
        val exportedKeyJson: String? = null,
        val lastRotationPreviousKey: String? = null,
        val lastRecoveryDid: String? = null,
        val feedback: IdentityCustodyFeedback? = null,
    ) : IdentityCustodyUiState {
        val isBusy: Boolean get() = activeAction != IdentityCustodyAction.IDLE
    }
}

/** Callbacks for driving identity custody actions from Account or Recovery screens. */
data class IdentityCustodyActions(
    val onExportKeyBackup: (passphrase: String) -> Unit = {},
    val onRotateKey: (passphrase: String) -> Unit = {},
    val onRecoverAccountKey: () -> Unit = {},
    val onLoadChangeHistory: () -> Unit = {},
    val onClearExportedKey: () -> Unit = {},
    val onDismissFeedback: () -> Unit = {},
)

/**
 * Coordinates [AccountIdentityRepository] custody operations while strictly gating every request
 * on the connected server's advertised protocol features.
 */
class IdentityCustodyController(
    private val identity: AccountIdentityRepository,
    private val connectedServer: ConnectedServer,
    private val loadRecoveryPhrase: suspend () -> List<String>?,
    private val scope: CoroutineScope,
    private val featureEnabled: Flow<Boolean> = flowOf(true),
    private val json: Json =
        Json {
            prettyPrint = true
            encodeDefaults = true
        },
) {
    private val _state = MutableStateFlow<IdentityCustodyUiState>(IdentityCustodyUiState.Unavailable)
    val state: StateFlow<IdentityCustodyUiState> = _state.asStateFlow()

    private var observeJob: Job? = null
    private var activeJob: Job? = null

    fun start() {
        if (observeJob?.isActive == true) return
        observeJob =
            scope.launch {
                combine(connectedServer.info, featureEnabled) { server, enabled ->
                    IdentityCustodyCapabilities.from(server, enabled)
                }.distinctUntilChanged()
                    .collect { capabilities ->
                        if (!capabilities.hasAny) {
                            activeJob?.cancel()
                            activeJob = null
                            _state.value = IdentityCustodyUiState.Unavailable
                        } else {
                            _state.update { current ->
                                when (current) {
                                    is IdentityCustodyUiState.Available -> current.copy(capabilities = capabilities)
                                    IdentityCustodyUiState.Unavailable -> IdentityCustodyUiState.Available(capabilities)
                                }
                            }
                        }
                    }
            }
    }

    fun exportKeyBackup(passphrase: String) {
        val current = availableWith { it.canExportKey } ?: return
        if (current.isBusy) return
        if (passphrase.isBlank()) {
            _state.value = current.copy(feedback = IdentityCustodyFeedback.PassphraseRequired)
            return
        }
        launchAction(IdentityCustodyAction.EXPORTING) {
            identity
                .exportSigningKey(passphrase)
                .fold(
                    onSuccess = { exported ->
                        val encoded = json.encodeToString(exported.exportedKey)
                        updateAvailable {
                            it.copy(
                                activeAction = IdentityCustodyAction.IDLE,
                                exportedKeyJson = encoded,
                                feedback = IdentityCustodyFeedback.KeyExported,
                            )
                        }
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        Napier.w("Could not export account key backup", error)
                        updateAvailable {
                            it.copy(
                                activeAction = IdentityCustodyAction.IDLE,
                                feedback = IdentityCustodyFeedback.OperationFailed(CustodyOperationKind.EXPORT),
                            )
                        }
                    },
                )
        }
    }

    fun rotateKey(passphrase: String) {
        val current = availableWith { it.canRotateKey } ?: return
        if (current.isBusy) return
        if (passphrase.isBlank()) {
            _state.value = current.copy(feedback = IdentityCustodyFeedback.PassphraseRequired)
            return
        }
        launchAction(IdentityCustodyAction.ROTATING) {
            identity
                .rotateSigningKey(passphrase)
                .fold(
                    onSuccess = { rotated ->
                        val encoded = json.encodeToString(rotated.exportedKey)
                        val shouldRefreshHistory =
                            (_state.value as? IdentityCustodyUiState.Available)?.history is IdentityChangeHistoryState.Loaded
                        updateAvailable {
                            it.copy(
                                activeAction = IdentityCustodyAction.IDLE,
                                exportedKeyJson = encoded,
                                lastRotationPreviousKey = rotated.previousPublicKeyDidKey,
                                feedback = IdentityCustodyFeedback.KeyRotated,
                            )
                        }
                        if (shouldRefreshHistory) refreshHistoryInline()
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        Napier.w("Could not replace server account key", error)
                        updateAvailable {
                            it.copy(
                                activeAction = IdentityCustodyAction.IDLE,
                                feedback = IdentityCustodyFeedback.OperationFailed(CustodyOperationKind.ROTATE),
                            )
                        }
                    },
                )
        }
    }

    fun recoverAccountKey() {
        val current = availableWith { it.canRecoverAccountKey } ?: return
        if (current.isBusy) return
        launchAction(IdentityCustodyAction.RECOVERING) {
            val phrase =
                try {
                    loadRecoveryPhrase()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Napier.w("Could not read the recovery phrase to restore the server key", error)
                    updateAvailable {
                        it.copy(
                            activeAction = IdentityCustodyAction.IDLE,
                            feedback = IdentityCustodyFeedback.RecoveryFailed(IdentityRecoveryFailure.DEVICE_ERROR),
                        )
                    }
                    return@launchAction
                }
            if (phrase.isNullOrEmpty()) {
                updateAvailable {
                    it.copy(
                        activeAction = IdentityCustodyAction.IDLE,
                        feedback = IdentityCustodyFeedback.PhraseMissing,
                    )
                }
                return@launchAction
            }
            identity
                .recoverIdentity(phrase)
                .fold(
                    onSuccess = { recovered ->
                        val shouldRefreshHistory =
                            (_state.value as? IdentityCustodyUiState.Available)?.history is IdentityChangeHistoryState.Loaded
                        updateAvailable {
                            it.copy(
                                activeAction = IdentityCustodyAction.IDLE,
                                lastRecoveryDid = recovered.did,
                                feedback = IdentityCustodyFeedback.KeyRecovered,
                            )
                        }
                        if (shouldRefreshHistory) refreshHistoryInline()
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        Napier.w("Could not restore the server account key with the recovery phrase", error)
                        val feedback =
                            (error as? IdentityRecoveryException)?.failure?.let(IdentityCustodyFeedback::RecoveryFailed)
                                ?: IdentityCustodyFeedback.OperationFailed(CustodyOperationKind.RECOVER)
                        updateAvailable {
                            it.copy(
                                activeAction = IdentityCustodyAction.IDLE,
                                feedback = feedback,
                            )
                        }
                    },
                )
        }
    }

    fun loadChangeHistory() {
        val current = availableWith { it.canViewChangeHistory } ?: return
        if (current.isBusy) return
        updateAvailable {
            it.copy(
                activeAction = IdentityCustodyAction.LOADING_HISTORY,
                history = IdentityChangeHistoryState.Loading,
                feedback = null,
            )
        }
        activeJob =
            scope.launch {
                refreshHistoryInline()
                updateAvailable { it.copy(activeAction = IdentityCustodyAction.IDLE) }
            }
    }

    fun clearExportedKey() {
        updateAvailable { it.copy(exportedKeyJson = null) }
    }

    fun dismissFeedback() {
        updateAvailable { it.copy(feedback = null) }
    }

    fun actions(): IdentityCustodyActions =
        IdentityCustodyActions(
            onExportKeyBackup = ::exportKeyBackup,
            onRotateKey = ::rotateKey,
            onRecoverAccountKey = ::recoverAccountKey,
            onLoadChangeHistory = ::loadChangeHistory,
            onClearExportedKey = ::clearExportedKey,
            onDismissFeedback = ::dismissFeedback,
        )

    private suspend fun refreshHistoryInline() {
        identity
            .getHostedPlcOperations()
            .fold(
                onSuccess = { entries ->
                    updateAvailable {
                        it.copy(history = IdentityChangeHistoryState.Loaded(entries))
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    Napier.w("Could not load account identity change history", error)
                    updateAvailable {
                        it.copy(
                            history = IdentityChangeHistoryState.Failed,
                            feedback = IdentityCustodyFeedback.OperationFailed(CustodyOperationKind.HISTORY),
                        )
                    }
                },
            )
    }

    private fun availableWith(check: (IdentityCustodyCapabilities) -> Boolean): IdentityCustodyUiState.Available? {
        val available = _state.value as? IdentityCustodyUiState.Available ?: return null
        return available.takeIf { check(it.capabilities) }
    }

    private fun launchAction(
        action: IdentityCustodyAction,
        block: suspend () -> Unit,
    ) {
        updateAvailable { it.copy(activeAction = action, feedback = null) }
        activeJob = scope.launch { block() }
    }

    private fun updateAvailable(transform: (IdentityCustodyUiState.Available) -> IdentityCustodyUiState.Available) {
        _state.update { current ->
            if (current is IdentityCustodyUiState.Available) transform(current) else current
        }
    }
}
