@file:OptIn(ExperimentalCoroutinesApi::class)

package app.logdate.feature.library.ui.arrange

import app.logdate.client.domain.places.NamePlacesUseCase
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.feature.library.ui.LibraryGroupTitle
import app.logdate.feature.library.ui.LibraryMediaSource
import app.logdate.feature.library.ui.buildLibraryMediaSources
import app.logdate.feature.postcards.memories.CanvasCover
import app.logdate.shared.model.stickers.Sticker
import io.github.aakira.napier.Napier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth

/**
 * Everything in the Library, arranged the way the person chose in [arrangement].
 *
 * @param canvases The postcards and carousels made so far. The Library shows the rest when they can't be read.
 * @param stickers The stickers made so far. The Library shows the rest when they can't be read.
 */
class LibraryContents(
    private val notesRepository: JournalNotesRepository,
    private val indexedMediaRepository: IndexedMediaRepository,
    private val namePlaces: NamePlacesUseCase,
    val arrangement: LibraryArrangement,
    canvases: Flow<List<CanvasCover>> = flowOf(emptyList()),
    stickers: Flow<List<Sticker>> = flowOf(emptyList()),
) {
    private val readableCanvases =
        canvases.catch { e ->
            Napier.w("Couldn't read postcards and carousels", e)
            emit(emptyList())
        }

    private val readableStickers =
        stickers.catch { e ->
            Napier.w("Couldn't read stickers", e)
            emit(emptyList())
        }

    /** Everything in the Library, newest first, however it is arranged. */
    internal fun observeAll(): Flow<List<LibraryMediaSource>> =
        combine(
            indexedMediaRepository.observeAllMedia(),
            notesRepository.mediaNotesObserved.distinctUntilChanged(),
            notesRepository.handwritingObserved,
            readableCanvases,
            readableStickers,
            ::buildLibraryMediaSources,
        )

    /**
     * What the grid shows, in its order.
     *
     * A kind that is no longer in the Library shows everything instead of nothing, and so does the
     * order by place while nothing in the Library has one.
     */
    internal fun observeArranged(): Flow<ArrangedLibrary> =
        combine(observeAll(), arrangement.kind, arrangement.order) { all, kind, order ->
            val kinds = LibraryKind.entries.filter { present -> all.any { it.kind == present } }
            val shownKind = kind.takeIf { it in kinds }
            val hasPlaces = all.any { it.location != null }
            ArrangedLibrary(
                all = all,
                groups = groupByMonth(if (shownKind == null) all else all.filter { it.kind == shownKind }),
                kinds = kinds,
                kind = shownKind,
                order = if (hasPlaces) order else LibraryOrder.Date,
                hasPlaces = hasPlaces,
            )
        }.flatMapLatest { byMonth ->
            when (byMonth.order) {
                LibraryOrder.Date -> flowOf(byMonth)
                LibraryOrder.Place -> observeByPlace(byMonth)
            }
        }

    private fun observeByPlace(byMonth: ArrangedLibrary): Flow<ArrangedLibrary> {
        val sources = byMonth.sources
        return namePlaces(sources.mapNotNullTo(mutableSetOf()) { it.location })
            .map { names -> byMonth.copy(groups = groupByPlace(sources, names)) }
    }
}

/** What the grid shows, and what else the person could choose to see. */
internal data class ArrangedLibrary(
    /** Everything in the Library, newest first. */
    val all: List<LibraryMediaSource>,
    val groups: List<LibrarySourceGroup>,
    /** The kinds the Library holds at least one of. */
    val kinds: List<LibraryKind>,
    /** The only kind in [groups], or null when they hold everything. */
    val kind: LibraryKind?,
    val order: LibraryOrder,
    /** Whether anything in the Library knows where it was made. */
    val hasPlaces: Boolean,
) {
    val sources: List<LibraryMediaSource> = groups.flatMap { it.sources }
}

internal data class LibrarySourceGroup(
    val title: LibraryGroupTitle,
    val sources: List<LibraryMediaSource>,
)

/** Groups [newestFirst] by the month each was made in. */
private fun groupByMonth(newestFirst: List<LibraryMediaSource>): List<LibrarySourceGroup> {
    val timeZone = TimeZone.currentSystemDefault()
    return newestFirst
        .groupBy {
            it.timestamp
                .toLocalDateTime(timeZone)
                .date.yearMonth
        }.map { (month, sources) -> LibrarySourceGroup(LibraryGroupTitle.Month(month), sources) }
}

/**
 * Groups [newestFirst] by the name of the place each was made in, the place with the most first.
 * Whatever has no name for its place comes last.
 */
private fun groupByPlace(
    newestFirst: List<LibraryMediaSource>,
    names: Map<NoteLocation, String>,
): List<LibrarySourceGroup> =
    newestFirst
        .groupBy { source -> source.location?.let(names::get) }
        .entries
        .sortedWith(compareBy<Map.Entry<String?, List<*>>> { it.key == null }.thenByDescending { it.value.size }.thenBy { it.key })
        .map { (name, sources) -> LibrarySourceGroup(LibraryGroupTitle.Place(name), sources) }
