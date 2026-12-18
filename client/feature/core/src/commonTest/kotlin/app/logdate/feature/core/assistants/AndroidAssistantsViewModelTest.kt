package app.logdate.feature.core.assistants

import app.logdate.client.domain.assistants.DeviceAssistantAccess
import app.logdate.client.repository.assistants.AssistantCapability
import app.logdate.client.repository.assistants.AssistantContentScope
import app.logdate.shared.model.Journal
import app.logdate.ui.navigation.RouteLoad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidAssistantsViewModelTest {
    private val travel = Journal(id = Uuid.parse("00000000-0000-4000-8000-000000000001"), title = "Travel")
    private val saved = MutableStateFlow(DeviceAssistantAccess())

    // Built after setUp installs the test dispatcher, which viewModelScope captures.
    private val model by lazy {
        AndroidAssistantsViewModel(
            access = saved,
            saveAccess = { saved.value = it },
            journals = MutableStateFlow(listOf(travel)),
        )
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun AndroidAssistantsViewModel.loaded() = state.filterIsInstance<RouteLoad.Ready<AndroidAssistantsUiState>>().first().value

    @Test
    fun `the screen has a loading state before access and journals arrive`() {
        val waiting =
            AndroidAssistantsViewModel(
                access = MutableStateFlow(DeviceAssistantAccess()),
                saveAccess = {},
                journals = emptyFlow(),
            )
        assertEquals(RouteLoad.Loading, waiting.state.value)
    }

    @Test
    fun `everything starts off with the person's journals to choose from`() =
        runTest {
            val state = model.loaded()
            assertEquals(listOf(AssistantJournalOption(travel.id, "Travel")), state.journals)
            assertEquals(AssistantAccessSelection(), state.access)
        }

    @Test
    fun `what the person turns on is saved and shown`() =
        runTest {
            model.loaded()
            model.setAccess(
                AssistantAccessSelection(
                    capabilities = setOf(AssistantCapability.READ_MEMORIES, AssistantCapability.START_CAPTURE),
                    journalIds = setOf(travel.id),
                ),
            )
            assertEquals(
                DeviceAssistantAccess(
                    capabilities = setOf(AssistantCapability.READ_MEMORIES, AssistantCapability.START_CAPTURE),
                    contentScope = AssistantContentScope(setOf(travel.id)),
                ),
                saved.value,
            )
            val shown = model.loaded()
            assertEquals(setOf(travel.id), shown.access.journalIds)
        }
}
