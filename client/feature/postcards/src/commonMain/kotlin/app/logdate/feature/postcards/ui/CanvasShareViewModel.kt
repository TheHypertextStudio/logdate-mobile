package app.logdate.feature.postcards.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.media.MediaManager
import app.logdate.client.sharing.SharingLauncher
import app.logdate.feature.postcards.model.PostcardDocument
import coil3.PlatformContext
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/** The finished images of a canvas, on their way to somewhere else. */
data class CanvasShareState(
    /** Where the finished images are, in slide order, or null until they are made. */
    val imageUris: List<String>? = null,
    /** How many images are made so far. */
    val made: Int = 0,
    val problem: ShareProblem? = null,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
)

enum class ShareProblem {
    NOT_MADE,
    NOT_SAVED,
}

/** Makes a canvas's images, then shares or saves them. */
class CanvasShareViewModel(
    private val exporter: CanvasExporter,
    private val sharing: SharingLauncher,
    private val media: MediaManager,
) : ViewModel() {
    private val _state = MutableStateFlow(CanvasShareState())
    val state: StateFlow<CanvasShareState> = _state.asStateFlow()
    private var making: Job? = null

    /** Makes the images again, replacing any made from an earlier version of the canvas. */
    fun make(
        document: PostcardDocument,
        stickerUris: Map<Uuid, String>,
        painter: CanvasPainter,
        context: PlatformContext,
    ) {
        making?.cancel()
        _state.value = CanvasShareState()
        making =
            viewModelScope.launch {
                val uris = exporter.export(document, stickerUris, painter, context) { made -> _state.update { it.copy(made = made) } }
                _state.value = if (uris == null) CanvasShareState(problem = ShareProblem.NOT_MADE) else CanvasShareState(imageUris = uris)
            }
    }

    /** Hands the images to another app, with [caption] for the apps that take words along with them. */
    fun share(
        title: String,
        caption: String,
    ) {
        val uris = _state.value.imageUris ?: return
        sharing.shareContent(text = caption.ifBlank { null }, mediaUris = uris, title = title.ifEmpty { null })
    }

    /** Copies the images to the device's photo library. */
    fun save() {
        val uris = _state.value.imageUris ?: return
        if (_state.value.isSaving || _state.value.isSaved) return
        _state.update { it.copy(isSaving = true, problem = null) }
        viewModelScope.launch {
            val isSaved =
                try {
                    uris.forEach { media.addToDefaultCollection(it) }
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Napier.e("Could not save finished images to the photo library", e)
                    false
                }
            _state.update { it.copy(isSaving = false, isSaved = isSaved, problem = if (isSaved) null else ShareProblem.NOT_SAVED) }
        }
    }
}
