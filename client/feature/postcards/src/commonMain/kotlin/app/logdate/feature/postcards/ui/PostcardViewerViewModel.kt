package app.logdate.feature.postcards.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.repository.postcards.Postcard
import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.client.repository.stickers.Sticker
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.postcards.memories.readDocument
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.PostcardDocument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/**
 * UI state for the Postcard viewer.
 */
sealed interface PostcardViewerUiState {
    data object Loading : PostcardViewerUiState

    data class Loaded(
        val document: PostcardDocument,
        val stickerUriMap: Map<Uuid, String> = emptyMap(),
    ) : PostcardViewerUiState

    /** It no longer exists, or this version can't read it. */
    data object Unavailable : PostcardViewerUiState
}

/**
 * ViewModel for the Postcard viewer screen.
 *
 * Observes a Postcard by ID together with the sticker library, so the viewer only shows a
 * Postcard once the stickers it places are resolved and follows later changes to either.
 */
class PostcardViewerViewModel(
    private val postcardId: Uuid,
    private val postcardRepository: PostcardRepository,
    stickerRepository: StickerRepository,
) : ViewModel() {
    val uiState: StateFlow<PostcardViewerUiState> =
        combine(
            postcardRepository.observePostcard(postcardId),
            stickerRepository.observeAllStickers(),
        ) { postcard, stickers -> viewerState(postcard, stickers) }
            .runningReduce { shown, next ->
                if (next is PostcardViewerUiState.Unavailable &&
                    shown is PostcardViewerUiState.Loaded
                ) {
                    shown
                } else {
                    next
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = PostcardViewerUiState.Loading,
            )

    private val _isDeleted = MutableStateFlow(false)

    /** Turns true once the Postcard is gone and the screen can close. The canvas stays in [uiState] until then. */
    val isDeleted: StateFlow<Boolean> = _isDeleted.asStateFlow()

    fun delete() {
        viewModelScope.launch {
            postcardRepository.deletePostcard(postcardId)
            _isDeleted.value = true
        }
    }

    private fun viewerState(
        postcard: Postcard?,
        stickers: List<Sticker>,
    ): PostcardViewerUiState {
        val document = postcard?.readDocument() ?: return PostcardViewerUiState.Unavailable
        val stickerRefs =
            document.elements
                .filterIsInstance<CanvasElement.Sticker>()
                .mapTo(mutableSetOf()) { it.stickerRef }
        val stickerUriMap =
            stickers
                .filter { it.id in stickerRefs }
                .associate { it.id to it.imageUri }
        return PostcardViewerUiState.Loaded(document, stickerUriMap)
    }
}
