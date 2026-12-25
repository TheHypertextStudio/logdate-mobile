package app.logdate.feature.library.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.datastore.LogdatePreferencesDataSource
import app.logdate.client.media.MediaSizes
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.feature.library.ui.arrange.ArrangedLibrary
import app.logdate.feature.library.ui.arrange.HandwrittenPages
import app.logdate.feature.library.ui.arrange.LibraryContents
import app.logdate.feature.library.ui.arrange.LibraryKind
import app.logdate.feature.library.ui.arrange.LibraryMenuState
import app.logdate.feature.library.ui.arrange.LibraryOrder
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.io.IOException
import kotlin.coroutines.CoroutineContext

/** Shows [contents] in the order and of the kind the person chose, at the photo size they chose. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    contents: LibraryContents,
    /** Where handwriting in the Library is read from. */
    val handwrittenPages: HandwrittenPages,
    indexedMediaRepository: IndexedMediaRepository,
    private val preferences: LogdatePreferencesDataSource,
    mediaSizes: MediaSizes,
    private val workContext: CoroutineContext = Dispatchers.Default,
) : ViewModel() {
    private val shapes = LibraryShapes(mediaSizes, indexedMediaRepository)
    private val arrangement = contents.arrangement
    private val retryRequests = MutableStateFlow(0)
    private val chosenPhotoSize = MutableStateFlow<LibraryPhotoSize?>(null)

    /** How big to draw photos: the last choice made on this device. Null until it has been read. */
    val photoSize: StateFlow<LibraryPhotoSize?> = chosenPhotoSize.asStateFlow()

    /** Whether photos shrink during a fast scroll, which can be turned off in Settings. */
    val shrinksWhenFast: StateFlow<Boolean> =
        preferences
            .observeLibraryShrinksWhenFast()
            .catch { e ->
                Napier.w("Couldn't read whether photos shrink during a fast scroll", e)
                emit(true)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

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

    /** Shows only this [kind], or everything when it is null. */
    fun showKind(kind: LibraryKind?) = arrangement.show(kind)

    fun arrangeBy(order: LibraryOrder) {
        viewModelScope.launch { arrangement.arrangeBy(order) }
    }

    val uiState: StateFlow<LibraryUiState> =
        retryRequests
            .flatMapLatest {
                val arranged =
                    contents.observeArranged().flatMapLatest { library ->
                        shapes.observe(library.sources).map { known -> library to known }
                    }
                combine(arranged, arrangement.order) { (library, known), chosenOrder -> toUiState(library, known, chosenOrder) }
                    .onStart {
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

    /** @param chosenOrder What the person chose, which the grid may still be getting ready for. */
    private fun toUiState(
        library: ArrangedLibrary,
        known: LibraryShapeLookup,
        chosenOrder: LibraryOrder,
    ): LibraryUiState =
        if (library.all.isEmpty()) {
            LibraryUiState.Empty
        } else {
            val order = if (library.hasPlaces) chosenOrder else library.order
            LibraryUiState.Content(
                groups =
                    library.groups.map { group ->
                        LibraryGridGroup(group.title, group.sources.map { it.toGridItem(known.shapeOf(it)) })
                    },
                totalCount = library.sources.size,
                menus =
                    LibraryMenuState(
                        order = order,
                        orders = if (library.hasPlaces) LibraryOrder.entries else listOf(LibraryOrder.Date),
                        isArranging = order != library.order,
                        kind = library.kind,
                        kinds = library.kinds,
                    ),
            )
        }

    private fun LibraryMediaSource.toGridItem(shape: Float?): LibraryMediaItem =
        LibraryMediaItem(
            uid = id,
            uri = uri,
            isVideo = isVideo,
            isAudio = isAudio,
            durationMs = durationMs,
            timestamp = timestamp,
            noteIds = noteIds,
            shape = shape,
            isHandwriting = isHandwriting,
            canvas = canvas,
            sticker = sticker,
        )
}
