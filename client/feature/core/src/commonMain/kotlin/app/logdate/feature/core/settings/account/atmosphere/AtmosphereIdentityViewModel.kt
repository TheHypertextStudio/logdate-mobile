package app.logdate.feature.core.settings.account.atmosphere

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.repository.account.AtmosphereIdentityRepository
import app.logdate.client.repository.account.AtmospherePasskeyConfirmer
import kotlinx.coroutines.flow.StateFlow

/**
 * ViewModel backing the Atmosphere & connected apps settings screen.
 *
 * Clears any in-memory one-time app password as soon as the screen leaves composition/scope.
 */
class AtmosphereIdentityViewModel(
    repository: AtmosphereIdentityRepository,
    passkeyConfirmer: AtmospherePasskeyConfirmer,
) : ViewModel() {
    private val controller =
        AtmosphereIdentityController(
            repository = repository,
            passkeyConfirmer = passkeyConfirmer,
            scope = viewModelScope,
        )

    val state: StateFlow<AtmosphereIdentityUiState> = controller.state

    init {
        controller.refresh()
    }

    fun actions(onBack: () -> Unit): AtmosphereIdentityActions = controller.actions(onBack)

    override fun onCleared() {
        controller.clearSensitiveState()
        super.onCleared()
    }
}
