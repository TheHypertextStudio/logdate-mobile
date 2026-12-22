package app.logdate.feature.stickers.segmentation

import androidx.compose.ui.graphics.ImageBitmap
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.stickerkit.AlphaMask
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

/**
 * A scriptable [StickerSegmentationEngine] for tests. Assign the `var`s to script results; the lists
 * and counters record what the code under test asked for.
 *
 * [prepare] publishes its outcome the way the real engines do, before the collector sees the status:
 * [ModelDownloadStatus.Completed] makes the model-backed tools [Capability.Available], and a failure
 * makes them `Unavailable(MODEL_INSTALL_FAILED)` until a later [prepare] completes. The real engine moves
 * the two model-backed tools together, so a failure that demotes `autoSubjects` demotes `pickSubject` with it.
 * A tool that is unavailable for another reason, or already available while `autoSubjects` is not demoted,
 * is left as it is.
 */
class FakeStickerSegmentationEngine(
    initialCapabilities: SegmentationCapabilities = SubjectToolsAvailable,
    override val engineId: String = ENGINE_ID,
) : StickerSegmentationEngine {
    val mutableCapabilities: MutableStateFlow<SegmentationCapabilities> = MutableStateFlow(initialCapabilities)
    override val capabilities: StateFlow<SegmentationCapabilities> = mutableCapabilities.asStateFlow()

    /** Emitted by every collection of [prepare], each status after its outcome is published. */
    var prepareStatuses: Flow<ModelDownloadStatus> = flowOf(ModelDownloadStatus.Completed)

    /** Answers [open]. The default opens a new [FakeSegmentationSession] and adds it to [sessions]. */
    var openHandler: (imageUri: String) -> OpenResult = {
        val session = FakeSegmentationSession()
        sessions += session
        OpenResult.Opened(session)
    }

    val openedUris: MutableList<String> = mutableListOf()
    val sessions: MutableList<FakeSegmentationSession> = mutableListOf()

    var prepareCollections: Int = 0
        private set

    override fun prepare(): Flow<ModelDownloadStatus> =
        flow {
            prepareCollections++
            emitAll(prepareStatuses.onEach(::publishOutcome))
        }

    private fun publishOutcome(status: ModelDownloadStatus) {
        mutableCapabilities.update { current ->
            val autoSubjects = current.autoSubjects.after(status)
            current.copy(
                autoSubjects = autoSubjects,
                pickSubject = if (autoSubjects == ModelInstallFailed) current.pickSubject.demoted() else current.pickSubject.after(status),
            )
        }
    }

    private fun Capability.demoted(): Capability =
        if (this is Capability.Unavailable && reason != UnavailableReason.MODEL_INSTALL_FAILED) this else ModelInstallFailed

    private fun Capability.after(status: ModelDownloadStatus): Capability =
        when {
            this is Capability.Unavailable && reason != UnavailableReason.MODEL_INSTALL_FAILED -> this
            status == ModelDownloadStatus.Completed -> Capability.Available
            status is ModelDownloadStatus.Failure && this != Capability.Available -> ModelInstallFailed
            else -> this
        }

    override suspend fun open(imageUri: String): OpenResult {
        openedUris += imageUri
        return openHandler(imageUri)
    }

    companion object {
        const val ENGINE_ID: String = "fake"

        private val ModelInstallFailed: Capability = Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED)

        /** Every subject tool both shipped engines offer. Neither offers [SegmentationCapabilities.promptAnything]. */
        val SubjectToolsAvailable: SegmentationCapabilities =
            SegmentationCapabilities(
                autoSubjects = Capability.Available,
                pickSubject = Capability.Available,
                promptAnything = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
            )
    }
}

/**
 * A scriptable [SegmentationSession]. Every call is recorded, including one made after [close]; like the real
 * sessions, a call after [close] fails with `Unexpected("the sticker session is closed")` and never reaches
 * the scripted handlers, and a [subjects] call that is still waiting when the session closes fails the same way.
 */
class FakeSegmentationSession(
    override val width: Int = DEFAULT_SIZE,
    override val height: Int = DEFAULT_SIZE,
) : SegmentationSession {
    var subjectsResult: Result<List<SubjectCandidate>> = Result.success(emptyList())

    /** When set, [subjects] waits for it, so a test can observe the detecting state. */
    var subjectsGate: CompletableDeferred<Unit>? = null
    var pickHandler: (NormalizedPoint) -> Result<AlphaMask?> = { Result.success(null) }
    var promptHandler: (SegmentationPrompt) -> Result<AlphaMask?> = { Result.success(null) }
    var cutoutHandler: (AlphaMask, Int) -> Result<CutoutArtwork?> = { mask, _ -> Result.success(fakeCutout(mask)) }

    val picks: MutableList<NormalizedPoint> = mutableListOf()
    val prompts: MutableList<SegmentationPrompt> = mutableListOf()
    val cutoutRequests: MutableList<CutoutRequest> = mutableListOf()

    var subjectsCalls: Int = 0
        private set
    var closed: Boolean = false
        private set

    /** Created on first read. Android host tests stub `android.graphics`, so read it only on desktop or iOS. */
    override val preview: ImageBitmap by lazy { ImageBitmap(width, height) }

    override suspend fun subjects(): Result<List<SubjectCandidate>> {
        subjectsCalls++
        if (closed) return closedFailure()
        subjectsGate?.await()
        if (closed) return closedFailure()
        return subjectsResult
    }

    override suspend fun pick(point: NormalizedPoint): Result<AlphaMask?> {
        picks += point
        if (closed) return closedFailure()
        return pickHandler(point)
    }

    override suspend fun prompt(prompt: SegmentationPrompt): Result<AlphaMask?> {
        prompts += prompt
        if (closed) return closedFailure()
        return promptHandler(prompt)
    }

    override suspend fun renderCutout(
        mask: AlphaMask,
        maxLongEdgePx: Int,
    ): Result<CutoutArtwork?> {
        cutoutRequests += CutoutRequest(mask, maxLongEdgePx)
        if (closed) return closedFailure()
        return cutoutHandler(mask, maxLongEdgePx)
    }

    override fun close() {
        closed = true
    }

    private fun <T> closedFailure(): Result<T> = Result.failure(SegmentationException(SegmentationError.Unexpected(CLOSED_MESSAGE)))

    companion object {
        const val DEFAULT_SIZE: Int = 8
        private const val CLOSED_MESSAGE = "the sticker session is closed"
    }
}

data class CutoutRequest(
    val mask: AlphaMask,
    val maxLongEdgePx: Int,
)

/** A subject whose mask is opaque wherever [inside] is true. */
fun fakeSubject(
    id: Int,
    width: Int,
    height: Int,
    score: Float = 1f,
    inside: (x: Int, y: Int) -> Boolean,
): SubjectCandidate {
    val alpha = ByteArray(width * height) { index -> if (inside(index % width, index / width)) 0xFF.toByte() else 0 }
    val mask = AlphaMask(width, height, alpha)
    val bounds = requireNotNull(mask.bounds()) { "fakeSubject $id selects no pixels" }
    return SubjectCandidate(id = id, mask = mask, bounds = bounds, score = score)
}

/** Artwork with placeholder bytes and a real digest of them. */
fun fakeCutout(mask: AlphaMask): CutoutArtwork {
    val bytes = byteArrayOf(0x52, 0x49, 0x46, 0x46)
    return CutoutArtwork(
        bytes = bytes,
        mimeType = "image/webp",
        width = mask.width,
        height = mask.height,
        mask = mask,
        sha256 = ArtworkDigest.sha256Hex(bytes),
    )
}
