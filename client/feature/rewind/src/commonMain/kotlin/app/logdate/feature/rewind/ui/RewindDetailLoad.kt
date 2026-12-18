@file:OptIn(ExperimentalCoroutinesApi::class)

package app.logdate.feature.rewind.ui

import app.logdate.client.domain.rewind.RewindQueryResult
import app.logdate.shared.model.Rewind
import io.github.aakira.napier.Napier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** How long a Rewind may stay on its loading frame before the screen offers to try again. */
internal val RewindLoadingTimeout = 10.seconds

/**
 * The detail screen's states for one Rewind, starting with [RewindDetailUiState.Loading].
 *
 * The Rewind is read once and shared by the panels and the waveforms, so opening a Rewind runs
 * one database query instead of one per consumer. A missing Rewind (deleted, or regenerated under
 * a new id) becomes [RewindDetailUiState.Error.NotFound]. Loading that lasts past [loadingTimeout]
 * becomes [RewindDetailUiState.Error.LoadingFailed], which the screen offers to retry; the Rewind
 * still replaces it if it arrives later.
 *
 * @param rewind The Rewind to show, emitting null while there is none
 * @param responsesFor The person's replies to the prompts of the Rewind with this id
 * @param repliesEnabled Whether reply chrome shows at all
 * @param panelsFor Builds the story panels for a loaded Rewind
 * @param waveformsFor Reads cached waveforms for a Rewind's recordings, keyed by audio URI
 * @param panelContext Where panels are built; the view model moves this work off the main thread
 */
internal fun <Replies> rewindDetailStates(
    rewind: Flow<Rewind?>,
    responsesFor: (Uuid) -> Flow<Replies>,
    repliesEnabled: Flow<Boolean>,
    panelsFor: suspend (Rewind, Replies, Boolean) -> List<RewindPanelUiState>,
    waveformsFor: (Flow<Rewind>) -> Flow<Map<String, List<Float>>>,
    panelContext: CoroutineContext,
    loadingTimeout: Duration = RewindLoadingTimeout,
): Flow<RewindDetailUiState> =
    channelFlow {
        send(RewindDetailUiState.Loading)
        // A failed query is carried as a value: thrown inside shareIn it would end this flow
        // instead of reaching the catch below.
        val shared =
            rewind
                .map { Result.success(it) }
                .catch { failure -> emit(Result.failure(failure)) }
                .shareIn(this, SharingStarted.WhileSubscribed(), replay = 1)
        val panels =
            shared
                .flatMapLatest { lookup ->
                    val loaded = lookup.getOrThrow()
                    if (loaded == null) {
                        flowOf(RewindDetailUiState.Error.NotFound)
                    } else {
                        // Replies are read for the Rewind actually shown, which can differ from
                        // the requested id when the Rewind was found by its period.
                        combine(responsesFor(loaded.uid), repliesEnabled) { replies, showReplies ->
                            val built = panelsFor(loaded, replies, showReplies)
                            if (built.isEmpty()) RewindDetailUiState.Error.EmptyContent else RewindDetailUiState.Success(built)
                        }
                    }
                }.flowOn(panelContext)
        // A missing Rewind has no recordings, so waveforms start empty rather than hold back NotFound.
        val waveforms = waveformsFor(shared.mapNotNull { it.getOrNull() }).onStart { emit(emptyMap()) }
        val slowLoad =
            launch {
                delay(loadingTimeout)
                Napier.e { "Rewind is still loading after $loadingTimeout" }
                send(RewindDetailUiState.Error.LoadingFailed)
            }
        combine(panels, waveforms) { state, cached -> state.withWaveforms(cached) }
            .catch { failure ->
                Napier.e("Error loading rewind", failure)
                emit(RewindDetailUiState.Error.LoadingFailed)
            }.collect { state ->
                slowLoad.cancel()
                send(state)
            }
    }

/**
 * The Rewind a card asked for: by its id, or, when no Rewind has that id any more, by the period
 * the card showed. A Rewind regenerated for its week gets a new id while a card can still hold
 * the old one; the period still finds it, and generates it when none exists yet.
 *
 * While the period's Rewind is being generated nothing is emitted, so the screen keeps its
 * loading frame. A period with nothing to show emits null; a failed generation fails the flow.
 *
 * @param byId The Rewind with the requested id, or null while none has it
 * @param byPeriod Looks up or generates the Rewind for the card's period; null when the card
 *   gave no period
 */
internal fun rewindByIdOrPeriod(
    byId: Flow<Rewind?>,
    byPeriod: Flow<RewindQueryResult>?,
): Flow<Rewind?> {
    if (byPeriod == null) return byId
    // Room re-emits on every change to the Rewinds table; restarting the period lookup on each
    // repeated "missing" would start its generation again.
    return byId.distinctUntilChanged().flatMapLatest { found ->
        if (found != null) {
            flowOf(found)
        } else {
            byPeriod.transform<RewindQueryResult, Rewind?> { result ->
                when (result) {
                    is RewindQueryResult.Success -> emit(result.rewind)
                    RewindQueryResult.Generating -> Unit
                    RewindQueryResult.NotReady, RewindQueryResult.NoneAvailable -> emit(null)
                    RewindQueryResult.Failed -> throw RewindGenerationFailedException()
                }
            }
        }
    }
}

/** Generating the Rewind for a card's period failed; the screen offers to try again. */
internal class RewindGenerationFailedException : IllegalStateException("The Rewind for this period could not be generated")
