package app.logdate.feature.stickers.maker

import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.feature.stickers.segmentation.Capability
import app.logdate.feature.stickers.segmentation.StickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.UnavailableReason
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Starts the subject finder's model download the first time a screen with a sticker action
 * appears, so the first sticker does not wait for it.
 *
 * One attempt per process. The sticker maker collects `prepare()` again when it opens a photo, so
 * a failed attempt is retried where it matters and its failure is shown there.
 */
class StickerModelPrefetcher(
    private val engine: StickerSegmentationEngine,
    private val scope: CoroutineScope,
) {
    private var started = false

    /** Call from the main thread. */
    fun prefetch() {
        if (started) return
        if (!engine.capabilities.value.autoSubjects
                .mayNeedModel()
        ) {
            return
        }
        started = true
        scope.launch {
            engine
                .prepare()
                .catch { error -> Napier.w("Sticker model prefetch failed", error) }
                .collect { status ->
                    if (status is ModelDownloadStatus.Failure) Napier.w("Sticker model prefetch ended with $status")
                }
        }
    }
}

/**
 * Android reports `Preparing(Idle)` until `prepare()` has been collected once, and `NeedsDownload`
 * once it knows the model is missing; both mean collecting `prepare()` may still be needed. After an
 * install failed that is not retried it reports `Unavailable(MODEL_INSTALL_FAILED)`, which collecting
 * `prepare()` again can clear. That is the only unavailability a retry can change: the platform not
 * supporting the tools, or Google Play services missing, stays.
 */
internal fun Capability.mayNeedModel(): Boolean =
    this is Capability.NeedsDownload ||
        this is Capability.Preparing ||
        this == Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED)
