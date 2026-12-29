package app.logdate.feature.core.settings.account.migration

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.repository.account.BlueskyMigrationAvailability
import app.logdate.client.repository.account.BlueskyMigrationCompletion
import app.logdate.client.repository.account.BlueskyMigrationException
import app.logdate.client.repository.account.BlueskyMigrationFailure
import app.logdate.client.repository.account.BlueskyMigrationMode
import app.logdate.client.repository.account.BlueskyMigrationPhase
import app.logdate.client.repository.account.BlueskyMigrationRepository
import app.logdate.client.repository.account.BlueskyMigrationStageResult
import app.logdate.client.repository.account.BlueskyMigrationStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Drives the 4-step Atmosphere account migration flow while keeping passwords and email confirmation
 * codes strictly in transient memory and clearing them as soon as they are used or discarded.
 */
class BlueskyMigrationViewModel(
    private val repository: BlueskyMigrationRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<BlueskyMigrationUiState>(BlueskyMigrationUiState.Checking)
    val state: StateFlow<BlueskyMigrationUiState> = _state.asStateFlow()

    private var lastStaged: BlueskyMigrationStageResult? = null
    private var lastInspectionHandle: String = ""
    private var lastSourcePdsUrl: String = ""

    init {
        checkAvailability()
    }

    fun checkAvailability() {
        _state.value = BlueskyMigrationUiState.Checking
        viewModelScope.launch {
            repository
                .checkAvailability()
                .fold(
                    onSuccess = { availability ->
                        when (availability) {
                            BlueskyMigrationAvailability.Unavailable -> {
                                _state.value = BlueskyMigrationUiState.Unavailable
                            }

                            is BlueskyMigrationAvailability.Available -> {
                                _state.value = stateForActiveStatus(availability.activeMigration)
                            }
                        }
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        val failure = (error as? BlueskyMigrationException)?.failure
                        _state.value =
                            if (failure == BlueskyMigrationFailure.UNAVAILABLE) {
                                BlueskyMigrationUiState.Unavailable
                            } else {
                                BlueskyMigrationUiState.Failed(
                                    error = BlueskyMigrationError.from(failure),
                                    canRetryConfirmation = false,
                                )
                            }
                    },
                )
        }
    }

    fun updateHandle(value: String) {
        updateSignIn { it.copy(handle = value, error = null) }
    }

    fun updateIdentifier(value: String) {
        updateSignIn { it.copy(identifier = value, error = null) }
    }

    fun updatePassword(value: String) {
        updateSignIn { it.copy(password = value, error = null) }
    }

    fun updateSourcePdsUrl(value: String) {
        updateSignIn { it.copy(sourcePdsUrl = value, error = null) }
    }

    fun toggleAdvanced() {
        updateSignIn { it.copy(showAdvanced = !it.showAdvanced, error = null) }
    }

    fun inspectAccount() {
        val current = _state.value as? BlueskyMigrationUiState.SignIn ?: return
        if (current.isSubmitting) return

        val handle = current.handle.trim()
        val password = current.password
        val identifier = current.identifier.trim().takeIf { current.showAdvanced && it.isNotEmpty() }
        val sourcePdsUrl = current.sourcePdsUrl.trim().takeIf { current.showAdvanced && it.isNotEmpty() }

        if (handle.isEmpty() || password.isEmpty()) {
            _state.value = current.copy(error = BlueskyMigrationError.FIELDS_REQUIRED)
            return
        }
        if (sourcePdsUrl != null && !sourcePdsUrl.startsWith("https://")) {
            _state.value = current.copy(error = BlueskyMigrationError.INVALID_SOURCE_PDS)
            return
        }

        _state.value = current.copy(isSubmitting = true, error = null)
        viewModelScope.launch {
            repository
                .inspect(
                    handle = handle,
                    sourcePdsUrl = sourcePdsUrl,
                    identifier = identifier,
                    password = password,
                ).fold(
                    onSuccess = { inspection ->
                        // Password is no longer needed after inspect succeeds; drop it immediately.
                        lastInspectionHandle = inspection.handle
                        lastSourcePdsUrl = inspection.currentPdsEndpoint ?: inspection.sourcePdsUrl
                        _state.value =
                            BlueskyMigrationUiState.ReviewMode(
                                inspection = inspection,
                                selectedMode = BlueskyMigrationMode.IDENTITY_ONLY,
                            )
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        val failure = (error as? BlueskyMigrationException)?.failure
                        if (failure == BlueskyMigrationFailure.UNAVAILABLE) {
                            _state.value = BlueskyMigrationUiState.Unavailable
                        } else {
                            updateSignIn {
                                it.copy(
                                    isSubmitting = false,
                                    error = BlueskyMigrationError.from(failure),
                                )
                            }
                        }
                    },
                )
        }
    }

    fun selectMode(mode: BlueskyMigrationMode) {
        _state.update { current ->
            if (current !is BlueskyMigrationUiState.ReviewMode || current.isStaging) return@update current
            if (mode == BlueskyMigrationMode.FULL_REPO && current.isFullRepoOverQuota) {
                return@update current.copy(error = BlueskyMigrationError.QUOTA_EXCEEDED)
            }
            current.copy(selectedMode = mode, error = null)
        }
    }

    fun stageMigration() {
        val current = _state.value as? BlueskyMigrationUiState.ReviewMode ?: return
        if (current.isStaging) return
        if (current.selectedMode == BlueskyMigrationMode.FULL_REPO && current.isFullRepoOverQuota) {
            _state.value = current.copy(error = BlueskyMigrationError.QUOTA_EXCEEDED)
            return
        }

        val sourceUrl = current.inspection.currentPdsEndpoint ?: current.inspection.sourcePdsUrl
        lastSourcePdsUrl = sourceUrl
        _state.value =
            BlueskyMigrationUiState.Progress(
                handle = current.inspection.handle,
                did = current.inspection.did,
                currentStep = BlueskyMigrationProgressStep.STAGING,
            )
        viewModelScope.launch {
            repository
                .stage(
                    migrationId = current.inspection.migrationId,
                    mode = current.selectedMode,
                ).fold(
                    onSuccess = { staged ->
                        lastStaged = staged
                        _state.value =
                            BlueskyMigrationUiState.ConfirmDirectory(
                                staged = staged,
                                sourcePdsUrl = sourceUrl,
                                plcToken = "",
                            )
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        val failure = (error as? BlueskyMigrationException)?.failure
                        when (failure) {
                            BlueskyMigrationFailure.UNAVAILABLE -> {
                                _state.value = BlueskyMigrationUiState.Unavailable
                            }

                            BlueskyMigrationFailure.QUOTA_EXCEEDED -> {
                                _state.value =
                                    current.copy(
                                        selectedMode = BlueskyMigrationMode.IDENTITY_ONLY,
                                        isStaging = false,
                                        error = BlueskyMigrationError.QUOTA_EXCEEDED,
                                    )
                            }

                            else -> {
                                _state.value =
                                    current.copy(
                                        isStaging = false,
                                        error = BlueskyMigrationError.from(failure),
                                    )
                            }
                        }
                    },
                )
        }
    }

    fun updatePlcToken(value: String) {
        _state.update { current ->
            if (current is BlueskyMigrationUiState.ConfirmDirectory && !current.isCompleting) {
                current.copy(plcToken = value, error = null)
            } else {
                current
            }
        }
    }

    fun confirmDirectoryUpdate() {
        val current = _state.value as? BlueskyMigrationUiState.ConfirmDirectory ?: return
        if (current.isCompleting) return

        val token = current.plcToken.trim()
        if (token.isEmpty()) {
            _state.value = current.copy(error = BlueskyMigrationError.CODE_REQUIRED)
            return
        }

        val staged = current.staged
        val sourceUrl = current.sourcePdsUrl.ifBlank { lastSourcePdsUrl }
        lastStaged = staged
        _state.value =
            BlueskyMigrationUiState.Progress(
                handle = staged.handle,
                did = staged.did,
                currentStep = BlueskyMigrationProgressStep.UPDATING_DIRECTORY,
            )
        viewModelScope.launch {
            repository
                .complete(
                    migrationId = staged.migrationId,
                    plcToken = token,
                    passkey = staged.passkey,
                ).fold(
                    onSuccess = { completion ->
                        lastStaged = null
                        _state.value = BlueskyMigrationUiState.Complete(completion = completion, sourcePdsUrl = sourceUrl)
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        val failure = (error as? BlueskyMigrationException)?.failure
                        if (failure == BlueskyMigrationFailure.UNAVAILABLE) {
                            lastStaged = null
                            _state.value = BlueskyMigrationUiState.Unavailable
                        } else if (
                            failure == BlueskyMigrationFailure.CONFIRMATION_FAILED ||
                            failure == BlueskyMigrationFailure.PASSKEY_CANCELLED ||
                            failure == BlueskyMigrationFailure.PASSKEY_FAILED ||
                            failure == BlueskyMigrationFailure.PASSKEY_UNAVAILABLE
                        ) {
                            // Clear token on confirmation failure so the user checks/re-enters it cleanly.
                            _state.value =
                                BlueskyMigrationUiState.ConfirmDirectory(
                                    staged = staged,
                                    sourcePdsUrl = sourceUrl,
                                    plcToken = "",
                                    error = BlueskyMigrationError.from(failure),
                                )
                        } else {
                            _state.value =
                                BlueskyMigrationUiState.Failed(
                                    error = BlueskyMigrationError.from(failure),
                                    canRetryConfirmation = failure != BlueskyMigrationFailure.NOT_FOUND,
                                    failedStep = BlueskyMigrationProgressStep.UPDATING_DIRECTORY,
                                )
                        }
                    },
                )
        }
    }

    fun retryFromFailure() {
        val failed = _state.value as? BlueskyMigrationUiState.Failed ?: return
        val staged = lastStaged
        if (failed.canRetryConfirmation && staged != null) {
            _state.value = BlueskyMigrationUiState.ConfirmDirectory(staged = staged, sourcePdsUrl = lastSourcePdsUrl, plcToken = "")
        } else if (failed.error == BlueskyMigrationError.UNREACHABLE || failed.error == BlueskyMigrationError.GENERIC) {
            checkAvailability()
        } else {
            startOver()
        }
    }

    fun checkCompletionStatus() {
        val current = _state.value as? BlueskyMigrationUiState.Complete ?: return
        if (current.isCheckingStatus) return
        _state.value = current.copy(isCheckingStatus = true, statusCheckNote = null)
        viewModelScope.launch {
            repository
                .getStatus(current.completion.migrationId)
                .fold(
                    onSuccess = { status ->
                        val updatedDeactivated = status.sourceDeactivated ?: current.completion.sourceDeactivated
                        _state.value =
                            current.copy(
                                completion =
                                    current.completion.copy(
                                        sourceDeactivated = updatedDeactivated,
                                        sourceDeactivationNote = status.sourceDeactivationNote,
                                        importedRecords = status.importedRecords,
                                        importedBlobs = status.importedBlobs,
                                        importedCollectionCounts =
                                            status.importedCollectionCounts.ifEmpty { current.completion.importedCollectionCounts },
                                    ),
                                sourcePdsUrl = status.sourcePdsUrl.ifBlank { current.sourcePdsUrl },
                                isCheckingStatus = false,
                                statusCheckNote = if (updatedDeactivated) null else status.sourceDeactivationNote,
                            )
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        _state.value = current.copy(isCheckingStatus = false)
                    },
                )
        }
    }

    fun back() {
        when (_state.value) {
            is BlueskyMigrationUiState.ReviewMode -> {
                _state.value = BlueskyMigrationUiState.SignIn(handle = lastInspectionHandle)
            }

            is BlueskyMigrationUiState.ConfirmDirectory -> {
                lastStaged = null
                _state.value = BlueskyMigrationUiState.SignIn(handle = lastInspectionHandle)
            }

            else -> {
                return
            }
        }
    }

    fun startOver() {
        clearSecrets()
        _state.value = BlueskyMigrationUiState.SignIn()
    }

    fun cancelFlow() {
        clearSecrets()
    }

    override fun onCleared() {
        clearSecrets()
        super.onCleared()
    }

    private fun clearSecrets() {
        lastStaged = null
        _state.update { current ->
            when (current) {
                is BlueskyMigrationUiState.SignIn -> current.copy(password = "")
                is BlueskyMigrationUiState.ConfirmDirectory -> current.copy(plcToken = "")
                else -> current
            }
        }
    }

    private fun stateForActiveStatus(status: BlueskyMigrationStatus?): BlueskyMigrationUiState {
        if (status == null) return BlueskyMigrationUiState.SignIn()
        lastSourcePdsUrl = status.sourcePdsUrl
        return when (status.phase) {
            BlueskyMigrationPhase.COMPLETE -> {
                BlueskyMigrationUiState.Complete(
                    completion =
                        BlueskyMigrationCompletion(
                            migrationId = status.migrationId,
                            did = status.did,
                            handle = status.handle,
                            mode = status.mode,
                            phase = status.phase,
                            logdatePdsActivated = true,
                            sourceDeactivated = status.sourceDeactivated ?: false,
                            sourceDeactivationNote = status.sourceDeactivationNote,
                            rotationKeys = listOfNotNull(status.reservedSigningKey),
                            importedRecords = status.importedRecords,
                            importedBlobs = status.importedBlobs,
                            importedCollectionCounts = status.importedCollectionCounts,
                        ),
                    sourcePdsUrl = status.sourcePdsUrl,
                )
            }

            BlueskyMigrationPhase.FAILED -> {
                BlueskyMigrationUiState.Failed(
                    error = BlueskyMigrationError.GENERIC,
                    canRetryConfirmation = false,
                    failureNote = status.failureReason,
                )
            }

            BlueskyMigrationPhase.STAGING -> {
                BlueskyMigrationUiState.Progress(
                    handle = status.handle,
                    did = status.did,
                    currentStep = BlueskyMigrationProgressStep.STAGING,
                )
            }

            BlueskyMigrationPhase.UPDATING_DIRECTORY -> {
                BlueskyMigrationUiState.Progress(
                    handle = status.handle,
                    did = status.did,
                    currentStep = BlueskyMigrationProgressStep.UPDATING_DIRECTORY,
                )
            }

            BlueskyMigrationPhase.ACTIVATING -> {
                BlueskyMigrationUiState.Progress(
                    handle = status.handle,
                    did = status.did,
                    currentStep = BlueskyMigrationProgressStep.ACTIVATING,
                )
            }

            BlueskyMigrationPhase.AWAITING_CONFIRMATION -> {
                BlueskyMigrationUiState.NeedsRestart(status)
            }

            BlueskyMigrationPhase.INSPECTED -> {
                BlueskyMigrationUiState.SignIn(handle = status.handle)
            }
        }
    }

    private fun updateSignIn(transform: (BlueskyMigrationUiState.SignIn) -> BlueskyMigrationUiState.SignIn) {
        _state.update { current ->
            if (current is BlueskyMigrationUiState.SignIn) transform(current) else current
        }
    }
}
