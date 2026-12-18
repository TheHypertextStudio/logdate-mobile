package app.logdate.feature.rewind.ui

import app.logdate.client.text.UiText
import app.logdate.shared.model.Rewind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * What the Rewind detail screen shows while a Rewind loads, goes missing, or takes too long.
 * Before this, a missing Rewind failed inside the database query and a slow one stayed on its
 * loading frame forever.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RewindDetailLoadTest {
    private val week = Instant.fromEpochMilliseconds(1_700_000_000_000L)
    private val rewind =
        Rewind(
            uid = Uuid.random(),
            startDate = week,
            endDate = week,
            generationDate = week,
            label = "2023#46",
            title = "A quiet week",
            content = emptyList(),
        )
    private val titlePanel =
        SubtitledRewindPanelUiState(
            title = "A quiet week",
            subtitle = UiText.Raw("Nov 14"),
            backgroundUri = null,
        )

    @Test
    fun `a Rewind that no longer exists shows as not found`() =
        runTest {
            val states = collect(rewind = flowOf(null))

            assertEquals(listOf(RewindDetailUiState.Loading, RewindDetailUiState.Error.NotFound), states)
        }

    @Test
    fun `a Rewind deleted or regenerated while open turns into not found`() =
        runTest {
            val stored = MutableStateFlow<Rewind?>(rewind)
            val states = collect(rewind = stored)

            stored.value = null
            runCurrent()

            assertIs<RewindDetailUiState.Success>(states[1])
            assertEquals(RewindDetailUiState.Error.NotFound, states.last())
        }

    @Test
    fun `a Rewind with no panels shows as empty`() =
        runTest {
            val states = collect(rewind = flowOf(rewind), panels = emptyList())

            assertEquals(RewindDetailUiState.Error.EmptyContent, states.last())
        }

    @Test
    fun `a Rewind still loading after ten seconds offers a retry, and still shows if it arrives later`() =
        runTest {
            val stored = MutableStateFlow<Rewind?>(null)
            // The query has not answered yet: nothing is emitted until the Rewind arrives.
            val states = collect(rewind = stored.filterNotNull())

            advanceTimeBy(RewindLoadingTimeout - 1.seconds)
            assertEquals(listOf(RewindDetailUiState.Loading), states)

            advanceTimeBy(2.seconds)
            assertEquals(RewindDetailUiState.Error.LoadingFailed, states.last())

            stored.value = rewind
            runCurrent()
            assertEquals(RewindDetailUiState.Success(listOf(titlePanel)), states.last())
        }

    @Test
    fun `a Rewind that loads in time never shows the retry`() =
        runTest {
            val states = collect(rewind = flowOf(rewind))

            advanceTimeBy(RewindLoadingTimeout * 2)

            assertEquals(listOf(RewindDetailUiState.Loading, RewindDetailUiState.Success(listOf(titlePanel))), states)
        }

    @Test
    fun `panels and waveforms read the Rewind with one query`() =
        runTest {
            var queries = 0
            val stored = MutableStateFlow<Rewind?>(rewind)
            val counted = stored.onStart { queries++ }

            collect(rewind = counted, waveforms = { rewinds -> rewinds.map { emptyMap() } })

            assertEquals(1, queries)
        }

    @Test
    fun `a failing query shows the retry instead of a blank screen`() =
        runTest {
            val failing = flowOf<Rewind?>(rewind).map { error("database closed") }

            val states = collect(rewind = failing)

            assertEquals(RewindDetailUiState.Error.LoadingFailed, states.last())
        }

    private fun TestScope.collect(
        rewind: Flow<Rewind?>,
        panels: List<RewindPanelUiState> = listOf(titlePanel),
        waveforms: (Flow<Rewind>) -> Flow<Map<String, List<Float>>> = { flowOf(emptyMap()) },
    ): List<RewindDetailUiState> {
        val states = mutableListOf<RewindDetailUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            rewindDetailStates(
                rewind = rewind,
                responses = flowOf(Unit),
                repliesEnabled = flowOf(true),
                panelsFor = { _, _, _ -> panels },
                waveformsFor = waveforms,
                panelContext = EmptyCoroutineContext,
            ).collect { states += it }
        }
        runCurrent()
        return states
    }
}
