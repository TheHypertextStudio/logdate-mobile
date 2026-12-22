package app.logdate.feature.postcards.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.postcards.memories.CanvasMemories
import app.logdate.feature.postcards.memories.FinishedCanvases
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.PostcardDocument
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlin.uuid.Uuid

/** Finished canvases, and where the stickers on them are stored. */
data class CanvasShelf(
    val canvases: List<PostcardDocument> = emptyList(),
    val stickerUris: Map<Uuid, String> = emptyMap(),
)

/** The carousels and postcards made about one day. */
class DayCanvasesViewModel(
    day: LocalDate,
    finished: FinishedCanvases,
    stickers: StickerRepository,
) : ViewModel() {
    val shelf: StateFlow<CanvasShelf> =
        combine(finished.observeDay(day), stickers.observeStickers()) { canvases, all ->
            CanvasShelf(canvases, all.associate { it.id to it.artwork.uri })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CanvasShelf())
}

/** What Rewind offers for a year. */
sealed interface YearCarousel {
    /** Nothing: the photos have not been read yet, or too few months have one. */
    data object None : YearCarousel

    /** A carousel can be made. [photos] has one from each month, in order. */
    data class Offer(
        val photos: List<MemoryPhoto>,
    ) : YearCarousel

    /** One was made already. */
    data class Made(
        val document: PostcardDocument,
        val stickerUris: Map<Uuid, String>,
    ) : YearCarousel
}

/** Whether a carousel of [year] can be made, or already was. */
class YearCarouselViewModel(
    year: Int,
    finished: FinishedCanvases,
    stickers: StickerRepository,
    memories: CanvasMemories,
) : ViewModel() {
    val carousel: StateFlow<YearCarousel> =
        combine(
            finished.observeYear(year),
            stickers.observeStickers(),
            flow { emit(memories.photoOfEachMonth(year).map { (_, photo) -> photo }) },
        ) { made, all, months ->
            when {
                made.isNotEmpty() -> YearCarousel.Made(made.first(), all.associate { it.id to it.artwork.uri })
                months.size >= MIN_MONTHS -> YearCarousel.Offer(months)
                else -> YearCarousel.None
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YearCarousel.None)

    private companion object {
        /** With fewer months than this it isn't a look back on a year. */
        const val MIN_MONTHS = 3
    }
}

/** The year to look back on when it is [today]: this year in December, last year in January, otherwise none. */
fun yearToLookBackOn(today: LocalDate): Int? =
    when (today.month) {
        Month.DECEMBER -> today.year
        Month.JANUARY -> today.year - 1
        else -> null
    }
