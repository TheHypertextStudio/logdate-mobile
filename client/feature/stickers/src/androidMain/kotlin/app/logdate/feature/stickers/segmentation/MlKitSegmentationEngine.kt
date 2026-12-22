package app.logdate.feature.stickers.segmentation

import android.content.Context
import android.graphics.Bitmap
import app.logdate.client.media.audio.download.ModelDownloadStatus
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallClient
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_CANCELED
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_FAILED
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Subject segmentation with ML Kit. Google Play services installs the model on demand when [prepare]
 * is collected; the manifest never requests it, so this app asks Play services for the model only then.
 *
 * ML Kit starts the model download itself when a segmenter runs without the model, which would bypass
 * [prepare]. Sessions therefore run ML Kit only after [prepare] has completed, and report
 * [SegmentationError.ModelNotReady] until then.
 *
 * Google Play services can refuse the first install request after a boot and accept the same request seconds
 * later. [prepare] waits and asks again a bounded number of times, reporting the model as downloading
 * meanwhile, so the first sticker does not open on an error. Refusals that waiting cannot change, and an
 * install that was cancelled, fail at once; collecting [prepare] again asks again.
 *
 * Nothing here keeps a segmenter: [prepare] creates one for its own checks and closes it, and each session
 * creates one for its own detections and closes it with the session.
 */
class MlKitSegmentationEngine(
    private val context: Context,
    private val mediaFilePath: (String) -> String?,
) : StickerSegmentationEngine {
    override val engineId: String = ENGINE_ID

    private val mutableCapabilities: MutableStateFlow<SegmentationCapabilities> by lazy {
        MutableStateFlow(capabilitiesFor(playServicesAvailable(), Capability.Preparing(ModelDownloadStatus.Idle)))
    }
    override val capabilities: StateFlow<SegmentationCapabilities> by lazy { mutableCapabilities.asStateFlow() }

    private val segmenterOptions: SubjectSegmenterOptions by lazy {
        val subjectOptions =
            SubjectSegmenterOptions.SubjectResultOptions
                .Builder()
                .enableConfidenceMask()
                .build()
        SubjectSegmenterOptions
            .Builder()
            .enableMultipleSubjects(subjectOptions)
            .build()
    }
    private val moduleInstallClient: ModuleInstallClient by lazy { ModuleInstall.getClient(context) }
    private val installMutex = Mutex()

    override fun prepare(): Flow<ModelDownloadStatus> =
        channelFlow {
            if (!refreshPlayServices()) {
                send(ModelDownloadStatus.NotSupported)
                return@channelFlow
            }
            installMutex.withLock {
                send(
                    ensureModelInstalled { progress ->
                        publish(progress)
                        trySend(progress)
                    },
                )
            }
        }

    override suspend fun open(imageUri: String): OpenResult {
        val bitmap =
            withContext(Dispatchers.IO) { AndroidRasters.decode(context, imageLocation(imageUri, mediaFilePath)) }
                ?: return OpenResult.Failed(SegmentationError.DecodeFailed)
        return OpenResult.Opened(session(bitmap))
    }

    internal fun session(bitmap: Bitmap): SegmentationSession = MlKitSegmentationSession(bitmap, createSegmenter = ::segmenterForDetection)

    /** Google Play services is checked before the model, and the model before any ML Kit object is created. */
    private fun segmenterForDetection(): Result<SubjectSegmenter> {
        if (!playServicesAvailable()) return Result.failure(SegmentationException(SegmentationError.PlayServicesMissing))
        if (!modelReady()) return Result.failure(SegmentationException(SegmentationError.ModelNotReady))
        return Result.success(newSegmenter())
    }

    private fun newSegmenter(): SubjectSegmenter = SubjectSegmentation.getClient(segmenterOptions)

    private fun playServicesAvailable(): Boolean =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    /** Reads Play services again, because it can be updated, disabled or restored while the app runs. */
    private fun refreshPlayServices(): Boolean {
        val available = playServicesAvailable()
        if (available == playServicesReported()) return available
        mutableCapabilities.value = capabilitiesFor(available, Capability.Preparing(ModelDownloadStatus.Idle))
        return available
    }

    private fun playServicesReported(): Boolean =
        mutableCapabilities.value.autoSubjects != Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING)

    private fun modelReady(): Boolean = mutableCapabilities.value.autoSubjects == Capability.Available

    private suspend fun ensureModelInstalled(onProgress: (ModelDownloadStatus) -> Unit): ModelDownloadStatus {
        val segmenter =
            try {
                newSegmenter()
            } catch (error: Exception) {
                Napier.e("Creating the ML Kit subject segmenter failed", error)
                return checkFailed(MlKitSegmentationMapping.installFailure(error)).status
            }
        try {
            return installWithRetries(segmenter, onProgress)
        } finally {
            segmenter.closeQuietly()
        }
    }

    private suspend fun installWithRetries(
        segmenter: SubjectSegmenter,
        onProgress: (ModelDownloadStatus) -> Unit,
    ): ModelDownloadStatus {
        var attempt = installIfMissing(segmenter, onProgress, retrying = false, mayRetry = RETRY_PAUSES.isNotEmpty())
        for ((index, pause) in RETRY_PAUSES.withIndex()) {
            if (!attempt.retry) break
            Napier.w("Retrying the ML Kit subject model install in $pause (retry ${index + 1} of ${RETRY_PAUSES.size})")
            onProgress(ModelDownloadStatus.Downloading(bytesDownloaded = 0L, totalBytes = null))
            delay(pause)
            attempt = installIfMissing(segmenter, onProgress, retrying = true, mayRetry = index < RETRY_PAUSES.lastIndex)
        }
        return attempt.status
    }

    /**
     * Checks for the model and installs it when it is missing. A failure that will be retried is not published,
     * and a repeat keeps the tools preparing instead of announcing the download again.
     */
    private suspend fun installIfMissing(
        segmenter: SubjectSegmenter,
        onProgress: (ModelDownloadStatus) -> Unit,
        retrying: Boolean,
        mayRetry: Boolean,
    ): InstallAttempt {
        val available =
            try {
                moduleInstallClient.areModulesAvailable(segmenter).await().areModulesAvailable()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Napier.e("Checking for the ML Kit subject model failed${statusCodeOf(error)}", error)
                return checkFailed(MlKitSegmentationMapping.installFailure(error))
            }
        if (available) return InstallAttempt(ModelDownloadStatus.Completed).also { publish(it.status) }
        if (!retrying) mutableCapabilities.value = capabilitiesFor(playServicesAvailable = true, Capability.NeedsDownload(bytes = null))
        val attempt = installModel(segmenter, onProgress)
        if (attempt.retry && mayRetry) return attempt
        publish(attempt.status)
        return attempt.copy(retry = false)
    }

    /** A check that failed says nothing about a model already confirmed installed, so it must not demote it. */
    private fun checkFailed(failure: ModelDownloadStatus.Failure): InstallAttempt {
        if (!modelReady()) publish(failure)
        return InstallAttempt(failure)
    }

    private suspend fun installModel(
        segmenter: SubjectSegmenter,
        onProgress: (ModelDownloadStatus) -> Unit,
    ): InstallAttempt {
        val terminal = CompletableDeferred<InstallAttempt>()
        val listener =
            InstallStatusListener { update ->
                val progress = update.progressInfo
                val status =
                    MlKitSegmentationMapping.installStatus(
                        installState = update.installState,
                        bytesDownloaded = progress?.bytesDownloaded,
                        totalBytes = progress?.totalBytesToDownload,
                        errorCode = update.errorCode,
                    ) ?: return@InstallStatusListener
                if (!status.isTerminal()) return@InstallStatusListener onProgress(status)
                if (status is ModelDownloadStatus.Failure) {
                    Napier.w(
                        "The ML Kit subject model install ended ${installStateName(
                            update.installState,
                        )} with error code ${update.errorCode}",
                    )
                }
                terminal.complete(
                    InstallAttempt(
                        status = status,
                        retry = MlKitSegmentationMapping.isTransientInstallFailure(update.installState, update.errorCode),
                    ),
                )
            }
        val request =
            ModuleInstallRequest
                .newBuilder()
                .addApi(segmenter)
                .setListener(listener)
                .build()
        return try {
            val response = moduleInstallClient.installModules(request).await()
            if (response.areModulesAlreadyInstalled()) {
                InstallAttempt(ModelDownloadStatus.Completed)
            } else {
                withTimeoutOrNull(INSTALL_TIMEOUT) { terminal.await() } ?: silentInstall()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Napier.e("Installing the ML Kit subject model failed${statusCodeOf(error)}", error)
            InstallAttempt(
                status = MlKitSegmentationMapping.installFailure(error),
                retry = MlKitSegmentationMapping.isTransientInstallFailure(error),
            )
        } finally {
            moduleInstallClient.unregisterListener(listener)
        }
    }

    private fun silentInstall(): InstallAttempt {
        Napier.w("The ML Kit subject model install reported nothing for $INSTALL_TIMEOUT")
        return InstallAttempt(ModelDownloadStatus.UnknownError)
    }

    private fun statusCodeOf(error: Exception): String =
        (error as? ApiException)
            ?.let {
                " with Google Play services status code ${it.statusCode}"
            }.orEmpty()

    private fun installStateName(installState: Int): String =
        when (installState) {
            STATE_FAILED -> "FAILED"
            STATE_CANCELED -> "CANCELED"
            else -> "in state $installState"
        }

    private fun publish(status: ModelDownloadStatus) {
        mutableCapabilities.value = capabilitiesFor(playServicesAvailable = true, MlKitSegmentationMapping.modelCapability(status))
    }

    private fun capabilitiesFor(
        playServicesAvailable: Boolean,
        model: Capability,
    ): SegmentationCapabilities = MlKitSegmentationMapping.capabilities(playServicesAvailable, model)

    companion object {
        const val ENGINE_ID: String = "mlkit-subject-segmentation"
        private val INSTALL_TIMEOUT = 10.minutes

        /** How long [prepare] waits before each repeat of an install Play services may accept later. */
        private val RETRY_PAUSES = listOf(10.seconds, 20.seconds, 30.seconds)
    }
}

/** How an install ended, and whether asking again is worth it. */
private data class InstallAttempt(
    val status: ModelDownloadStatus,
    val retry: Boolean = false,
)

private fun ModelDownloadStatus.isTerminal(): Boolean = this is ModelDownloadStatus.Completed || this is ModelDownloadStatus.Failure
