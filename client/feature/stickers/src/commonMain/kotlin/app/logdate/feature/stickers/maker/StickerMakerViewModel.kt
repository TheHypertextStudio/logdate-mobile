package app.logdate.feature.stickers.maker

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.stickerkit.AlphaMask
import app.logdate.client.stickerkit.StickerContour
import app.logdate.client.stickerkit.StickerOutline
import app.logdate.feature.stickers.maker.launch.PickedPhoto
import app.logdate.feature.stickers.segmentation.Capability
import app.logdate.feature.stickers.segmentation.CutoutArtwork
import app.logdate.feature.stickers.segmentation.MaskEdits
import app.logdate.feature.stickers.segmentation.OpenResult
import app.logdate.feature.stickers.segmentation.SegmentationError
import app.logdate.feature.stickers.segmentation.SegmentationSession
import app.logdate.feature.stickers.segmentation.StickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.SubjectCandidate
import app.logdate.shared.model.stickers.StickerStyle
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.uuid.Uuid

/**
 * One visit to the sticker maker: opens a photo with the segmentation engine, finds its subjects,
 * cuts them out and saves the sticker.
 *
 * Each step replaces the one before, so opening another photo or retrying cancels whatever was
 * still running. The open [SegmentationSession] belongs to this view model and is closed when the
 * photo changes or the maker goes away; retrying a step after the photo opened reuses it rather
 * than decoding the photo again. Previews are decoded into memory and never written to disk
 * before the sticker is saved.
 */
class StickerMakerViewModel(
    private val sourceUri: String?,
    private val sourceNoteId: Uuid?,
    private val engine: StickerSegmentationEngine,
    private val saver: StickerSaver,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val _state = MutableStateFlow<StickerMakerState>(StickerMakerState.Start)
    val state: StateFlow<StickerMakerState> = _state.asStateFlow()

    private var activeUri: String? = null
    private var session: SegmentationSession? = null
    private var workingMask: AlphaMask? = null
    private var cutout: CutoutArtwork? = null
    private var style: StickerStyle = StickerStyle.Default
    private var retryAction: (suspend () -> Unit)? = null
    private var step: Job? = null

    init {
        sourceUri?.let(::open)
    }

    /** Opens [uri], replacing any photo that was open. */
    fun open(uri: String) {
        launchStep { openPhoto(uri) }
    }

    /**
     * Copies a photo the picker handed over into LogDate's media, then opens the copy. The copy runs in
     * this view model's scope, so a rotation that recreates the screen does not stop it.
     */
    fun importPhoto(photo: PickedPhoto) {
        launchStep {
            _state.value = StickerMakerState.Preparing(PreparingStep.AddingPhoto)
            val copied = copyPicked(photo) ?: return@launchStep fail(StickerMakerError.PhotoNotImported)
            openPhoto(copied)
        }
    }

    /** Repeats the step that failed, when its failure offered a retry. */
    fun retry() {
        if (_state.value !is StickerMakerState.Failed) return
        val action = retryAction ?: return
        launchStep { action() }
    }

    /** Leaves the current photo for the start, where another photo can be chosen. */
    fun chooseAnotherPhoto() {
        step?.cancel()
        closeSession()
        retryAction = null
        _state.value = StickerMakerState.Start
    }

    /** A launcher could not hand over a photo. */
    fun onPhotoUnavailable(error: StickerMakerError) {
        step?.cancel()
        fail(error)
    }

    fun save() {
        val styling = _state.value as? StickerMakerState.Styling ?: return
        launchStep { saveSticker(styling) }
    }

    override fun onCleared() {
        closeSession()
    }

    private fun launchStep(work: suspend () -> Unit) {
        step?.cancel()
        step = viewModelScope.launch { work() }
    }

    private suspend fun copyPicked(photo: PickedPhoto): String? =
        try {
            photo.copy()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Napier.e("Copying a chosen photo for a sticker failed", error)
            null
        }

    private suspend fun openPhoto(uri: String) {
        closeSession()
        activeUri = uri
        style = StickerStyle.Default
        _state.value = StickerMakerState.Preparing(PreparingStep.OpeningPhoto)
        val opened =
            when (val result = engine.open(uri)) {
                is OpenResult.Opened -> result.session
                is OpenResult.Failed -> return failSegmentation(result.error, retry = suspend { openPhoto(uri) })
            }
        session = opened
        findSubjects(opened)
    }

    private suspend fun findSubjects(opened: SegmentationSession) {
        if (!awaitAutoSubjects(opened)) return
        _state.value = StickerMakerState.Preparing(PreparingStep.FindingSubjects)
        val subjects =
            opened.subjects().getOrElse { error ->
                return failSegmentation(error.toSegmentationError(), retry = suspend { findSubjects(opened) })
            }
        if (subjects.isEmpty()) return fail(StickerMakerError.NothingDetected)
        workingMask = withContext(computeDispatcher) { subjects.map(SubjectCandidate::mask).reduce(MaskEdits::union) }
        cutOut()
    }

    /** True when automatic subjects can be asked for; otherwise the state already says why not. */
    private suspend fun awaitAutoSubjects(opened: SegmentationSession): Boolean {
        val capability = engine.capabilities.value.autoSubjects
        if (capability == Capability.Available) return true
        if (capability is Capability.Unavailable && !capability.mayNeedModel()) {
            fail(StickerMakerError.AutoSubjectsUnavailable(capability.reason))
            return false
        }
        val failed = prepareModel() ?: return true
        val after = engine.capabilities.value.autoSubjects
        if (after is Capability.Unavailable && !after.mayNeedModel()) {
            fail(StickerMakerError.AutoSubjectsUnavailable(after.reason))
            return false
        }
        val retry = suspend { findSubjects(opened) }.takeIf { failed != ModelDownloadStatus.NotSupported }
        fail(StickerMakerError.ModelInstallFailed(failed), retry = retry)
        return false
    }

    /** Collects `prepare()`, showing the download; the failure it ended with, or null once the model is ready. */
    private suspend fun prepareModel(): ModelDownloadStatus.Failure? {
        var failure: ModelDownloadStatus.Failure? = null
        engine
            .prepare()
            .catch { error ->
                Napier.w("Preparing the subject finder failed", error)
                failure = ModelDownloadStatus.UnknownError
            }.collect { status ->
                when (status) {
                    is ModelDownloadStatus.Downloading -> showDownload(status.fraction)

                    ModelDownloadStatus.Extracting -> showDownload(null)

                    ModelDownloadStatus.Checking,
                    ModelDownloadStatus.ManagedBySystem,
                    ModelDownloadStatus.Idle,
                    ModelDownloadStatus.Completed,
                    -> Unit

                    is ModelDownloadStatus.Failure -> failure = status
                }
            }
        return failure
    }

    private fun showDownload(fraction: Float?) {
        _state.value = StickerMakerState.Preparing(PreparingStep.DownloadingModel(fraction))
    }

    private suspend fun cutOut() {
        val opened = session ?: return
        val mask = workingMask ?: return
        _state.value = StickerMakerState.Preparing(PreparingStep.CuttingOut)
        val rendered = withContext(computeDispatcher) { opened.renderCutout(MaskEdits.feather(mask)) }
        val artwork =
            rendered.getOrElse { error ->
                Napier.e("Rendering the cut-out failed", error)
                return failCutout(error.toSegmentationError())
            } ?: return fail(StickerMakerError.NothingSelected)
        val bitmap =
            withContext(computeDispatcher) { decodeArtwork(artwork) }
                ?: return fail(StickerMakerError.CutoutFailed, retry = ::cutOut)
        cutout = artwork
        _state.value = StickerMakerState.Styling(bitmap, outlineFor(artwork, style), style)
    }

    /** A cut-out that trying again can make is [StickerMakerError.CutoutFailed]; anything else names its cause. */
    private fun failCutout(error: SegmentationError) {
        if (error.isRetryable) return fail(StickerMakerError.CutoutFailed, retry = ::cutOut)
        fail(error.toMakerError())
    }

    private suspend fun outlineFor(
        artwork: CutoutArtwork,
        look: StickerStyle,
    ): StickerOutline = withContext(computeDispatcher) { StickerContour.compute(artwork.mask, look.outlineWidth) }

    @OptIn(ExperimentalResourceApi::class)
    private fun decodeArtwork(artwork: CutoutArtwork): ImageBitmap? =
        runCatching { artwork.bytes.decodeToImageBitmap() }
            .onFailure { Napier.e("Decoding the cut-out for its preview failed", it) }
            .getOrNull()

    private suspend fun saveSticker(styling: StickerMakerState.Styling) {
        val artwork = cutout ?: return
        val mask = workingMask ?: return
        val uri = activeUri ?: return
        style = styling.style
        _state.value = StickerMakerState.Saving(styling.bitmap, styling.outline, styling.style)
        val draft =
            StickerDraft(
                cutout = artwork,
                mask = mask,
                style = styling.style,
                sourceUri = uri,
                sourceNoteId = sourceNoteId.takeIf { uri == sourceUri },
                engineId = engine.engineId,
            )
        val sticker = saver.save(draft) ?: return fail(StickerMakerError.SaveFailed, retry = suspend { saveSticker(styling) })
        _state.value = StickerMakerState.Saved(sticker.id, styling.bitmap, styling.outline, sticker.style)
    }

    private fun failSegmentation(
        error: SegmentationError,
        retry: suspend () -> Unit,
    ) {
        fail(error.toMakerError(), retry = retry.takeIf { error.isRetryable })
    }

    private fun fail(
        error: StickerMakerError,
        retry: (suspend () -> Unit)? = null,
    ) {
        retryAction = retry
        _state.value = StickerMakerState.Failed(error, canRetry = retry != null)
    }

    private fun closeSession() {
        workingMask = null
        cutout = null
        val open = session ?: return
        session = null
        runCatching { open.close() }.onFailure { Napier.w("Closing a segmentation session failed", it) }
    }
}
