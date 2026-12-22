package app.logdate.feature.postcards.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.postcards.memories.FinishedCanvases
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** Every postcard and carousel made so far, newest first. */
class PostcardsCollectionViewModel(
    finished: FinishedCanvases,
    stickers: StickerRepository,
) : ViewModel() {
    /** Null until they have been read. */
    val shelf: StateFlow<CanvasShelf?> =
        combine(finished.observeAll(), stickers.observeStickers()) { canvases, all ->
            CanvasShelf(canvases, all.associate { it.id to it.artwork.uri })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
