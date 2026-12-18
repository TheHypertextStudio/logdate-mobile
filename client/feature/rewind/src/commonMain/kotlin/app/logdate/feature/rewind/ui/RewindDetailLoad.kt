package app.logdate.feature.rewind.ui

import app.logdate.shared.model.Rewind
import io.github.aakira.napier.Napier
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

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
 * @param rewind The Rewind by id, emitting null while none has that id
 * @param responses The person's replies to the Rewind's prompts
 * @param repliesEnabled Whether reply chrome shows at all
 * @param panelsFor Builds the story panels for a loaded Rewind
 * @param waveformsFor Reads cached waveforms for a Rewind's recordings, keyed by audio URI
 * @param panelContext Where panels are built; the view model moves this work off the main thread
 */
internal fun <Replies> rewindDetailStates(
    rewind: Flow<Rewind?>,
    responses: Flow<Replies>,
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
            combine(shared, responses, repliesEnabled) { lookup, replies, showReplies ->
                val loaded = lookup.getOrThrow()
                if (loaded == null) {
                    RewindDetailUiState.Error.NotFound
                } else {
                    val built = panelsFor(loaded, replies, showReplies)
                    if (built.isEmpty()) RewindDetailUiState.Error.EmptyContent else RewindDetailUiState.Success(built)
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
