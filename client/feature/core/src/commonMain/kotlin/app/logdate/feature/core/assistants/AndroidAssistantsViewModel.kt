package app.logdate.feature.core.assistants

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.domain.assistants.DeviceAssistantAccess
import app.logdate.client.repository.assistants.AssistantContentScope
import app.logdate.shared.model.Journal
import app.logdate.ui.navigation.RouteLoad
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The journals the person can share and what they allow assistants on this phone today. */
data class AndroidAssistantsUiState(
    val journals: List<AssistantJournalOption>,
    val access: AssistantAccessSelection,
)

/** Shows and saves what assistants on this phone may see and do. */
class AndroidAssistantsViewModel(
    access: Flow<DeviceAssistantAccess>,
    private val saveAccess: suspend (DeviceAssistantAccess) -> Unit,
    journals: Flow<List<Journal>>,
) : ViewModel() {
    /** Loading until the saved access and the journals have loaded, so the screen always has something to draw. */
    val state: StateFlow<RouteLoad<AndroidAssistantsUiState>> =
        combine(access, journals) { allowed, all ->
            RouteLoad.Ready(
                AndroidAssistantsUiState(
                    journals = all.map { AssistantJournalOption(it.id, it.title) },
                    access = allowed.toSelection(),
                ),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MILLIS), RouteLoad.Loading)

    fun setAccess(selection: AssistantAccessSelection) {
        viewModelScope.launch { saveAccess(selection.toDeviceAccess()) }
    }
}

private const val STOP_SHARING_AFTER_MILLIS = 5_000L

internal fun DeviceAssistantAccess.toSelection() =
    AssistantAccessSelection(capabilities, contentScope.journalIds, contentScope.includeUnfiled)

internal fun AssistantAccessSelection.toDeviceAccess() =
    DeviceAssistantAccess(capabilities, AssistantContentScope(journalIds, includeUnfiled = includeUnfiled))
