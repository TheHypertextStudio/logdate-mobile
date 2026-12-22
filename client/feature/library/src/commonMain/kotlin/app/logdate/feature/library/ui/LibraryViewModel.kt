package app.logdate.feature.library.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.datastore.LogdatePreferencesDataSource
import app.logdate.client.media.MediaSizeReader
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.media.IndexedMediaRepository
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import kotlinx.io.IOException
import kotlin.coroutines.CoroutineContext

/**
 * ViewModel for the Library screen.
 *
 * Observes the Library's visible media set, preferring indexed media when available and
 * falling back to note-backed photos/videos so existing media still appears.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val notesRepository: JournalNotesRepository,
    private val indexedMediaRepository: IndexedMediaRepository,
    private val preferences: LogdatePreferencesDataSource,
    sizeReader: MediaSizeReader,
    private val workContext: CoroutineContext = Dispatchers.Default,
) : ViewModel() {
    private val shapes = LibraryShapes(sizeReader, indexedMediaRepository)
    private val retryRequests = MutableStateFlow(0)
    private val chosenPhotoSize = MutableStateFlow<LibraryPhotoSize?>(null)

    /** How big to draw photos: the last choice made on this device. Null until it has been read. */
    val photoSize: StateFlow<LibraryPhotoSize?> = chosenPhotoSize.asStateFlow()

    init {
        viewModelScope.launch {
            val saved =
                preferences
                    .observeLibraryPhotoSize()
                    .catch { e ->
                        Napier.w("Couldn't read the Library's photo size", e)
                        emit(null)
                    }.first()
            chosenPhotoSize.compareAndSet(null, LibraryPhotoSize.named(saved))
        }
    }

    /** Draws photos at [size] from now on, also the next time the Library opens. */
    fun setPhotoSize(size: LibraryPhotoSize) {
        chosenPhotoSize.value = size
        viewModelScope.launch {
            try {
                preferences.setLibraryPhotoSize(size.name)
            } catch (e: IOException) {
                Napier.w("Couldn't save the Library's photo size", e)
            }
        }
    }

    fun retry() {
        retryRequests.value += 1
    }

    val uiState: StateFlow<LibraryUiState> =
        retryRequests
            .flatMapLatest {
                combine(
                    indexedMediaRepository.observeAllMedia(),
                    notesRepository.mediaNotesObserved.distinctUntilChanged(),
                    ::buildLibraryMediaSources,
                ).flatMapLatest { sources ->
                    shapes.observe(sources).map { known -> toUiState(sources, known) }
                }.onStart {
                    // Photos appear at the size last chosen, never at another one first.
                    chosenPhotoSize.filterNotNull().first()
                }.flowOn(workContext)
                    .onStart { emit(LibraryUiState.Loading) }
                    .catch { e ->
                        Napier.e("Failed to load library media", e)
                        emit(LibraryUiState.Error)
                    }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = LibraryUiState.Loading,
            )

    private fun toUiState(
        mediaSources: List<LibraryMediaSource>,
        known: LibraryShapeLookup,
    ): LibraryUiState =
        if (mediaSources.isEmpty()) {
            LibraryUiState.Empty
        } else {
            LibraryUiState.Content(
                groups = groupByMonth(mediaSources, known),
                totalCount = mediaSources.size,
            )
        }

    /** Groups media that [buildLibraryMediaSources] already returns newest first. */
    private fun groupByMonth(
        mediaItems: List<LibraryMediaSource>,
        known: LibraryShapeLookup,
    ): List<LibraryGridGroup> {
        val timeZone = TimeZone.currentSystemDefault()
        return mediaItems
            .groupBy { media ->
                media.timestamp
                    .toLocalDateTime(timeZone)
                    .date.yearMonth
            }.map { (month, items) -> LibraryGridGroup(month, items.map { it.toGridItem(known.shapeOf(it)) }) }
    }

    private fun LibraryMediaSource.toGridItem(shape: Float?): LibraryMediaItem =
        LibraryMediaItem(
            uid = id,
            uri = uri,
            isVideo = isVideo,
            isAudio = isAudio,
            durationMs = durationMs,
            timestamp = timestamp,
            noteIds = matchingNotes.map { it.uid },
            shape = shape,
        )
}
