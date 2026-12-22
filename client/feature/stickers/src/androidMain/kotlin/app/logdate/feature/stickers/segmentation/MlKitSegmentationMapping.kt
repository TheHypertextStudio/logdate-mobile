package app.logdate.feature.stickers.segmentation

import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.stickerkit.AlphaMask
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusCodes
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_CANCELED
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_DOWNLOADING
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_DOWNLOAD_PAUSED
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_FAILED
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_INSTALLING
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_PENDING
import com.google.mlkit.common.MlKitException
import java.nio.FloatBuffer
import kotlin.math.min

/** Translations from ML Kit and Google Play services values to the segmentation contract. */
internal object MlKitSegmentationMapping {
    private const val INCLUDED_CONFIDENCE = 0.5f

    /**
     * Status codes that say Google Play services itself cannot be used: it is missing, disabled, invalid, needs
     * an update, or the API is not connected. Waiting does not change them, and no model install can happen
     * here until a person fixes Play services.
     */
    private val PLAY_SERVICES_UNUSABLE =
        setOf(
            ConnectionResult.SERVICE_MISSING,
            ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED,
            ConnectionResult.SERVICE_DISABLED,
            ConnectionResult.SERVICE_INVALID,
            CommonStatusCodes.API_NOT_CONNECTED,
        )

    /**
     * Places a subject-local confidence mask at its offset in a full-image 8-bit mask.
     *
     * ML Kit does not document how `Subject.getConfidenceMask()` is laid out. This relies on one float per
     * pixel of the subject's [subjectWidth] by [subjectHeight] rectangle, row-major with a stride of
     * [subjectWidth], the first value at ([startX], [startY]). A buffer laid out any other way would shift
     * the mask without raising an error. Only the size can be checked here, so the segmentation session
     * rejects a buffer that does not hold [subjectWidth] times [subjectHeight] values; the stride itself
     * is an assumption about ML Kit.
     */
    fun subjectMask(
        confidences: FloatBuffer,
        startX: Int,
        startY: Int,
        subjectWidth: Int,
        subjectHeight: Int,
        imageWidth: Int,
        imageHeight: Int,
    ): AlphaMask {
        val alpha = ByteArray(imageWidth * imageHeight)
        val count = min(subjectWidth * subjectHeight, confidences.limit())
        for (index in 0 until count) {
            val x = startX + index % subjectWidth
            val y = startY + index / subjectWidth
            if (x !in 0 until imageWidth || y !in 0 until imageHeight) continue
            alpha[y * imageWidth + x] = confidenceToAlpha(confidences.get(index)).toByte()
        }
        return AlphaMask(imageWidth, imageHeight, alpha)
    }

    /** The mean confidence of the pixels a subject includes, or 0 when it includes none. */
    fun subjectScore(
        confidences: FloatBuffer,
        count: Int,
    ): Float {
        var sum = 0.0
        var included = 0
        for (index in 0 until min(count, confidences.limit())) {
            val confidence = confidences.get(index).coerceIn(0f, 1f)
            if (confidence.isNaN() || confidence < INCLUDED_CONFIDENCE) continue
            sum += confidence
            included++
        }
        return if (included == 0) 0f else (sum / included).toFloat()
    }

    /** One module install update as a download status, or null for updates that carry no state. */
    fun installStatus(
        installState: Int,
        bytesDownloaded: Long?,
        totalBytes: Long?,
        errorCode: Int,
    ): ModelDownloadStatus? =
        when (installState) {
            STATE_PENDING, STATE_DOWNLOADING, STATE_DOWNLOAD_PAUSED -> {
                ModelDownloadStatus.Downloading(
                    bytesDownloaded = bytesDownloaded ?: 0L,
                    totalBytes = totalBytes?.takeIf { it > 0 },
                )
            }

            STATE_INSTALLING -> {
                ModelDownloadStatus.Extracting
            }

            STATE_COMPLETED -> {
                ModelDownloadStatus.Completed
            }

            STATE_FAILED -> {
                installFailure(errorCode)
            }

            STATE_CANCELED -> {
                ModelDownloadStatus.UnknownError
            }

            else -> {
                null
            }
        }

    fun installFailure(statusCode: Int): ModelDownloadStatus.Failure =
        when (statusCode) {
            ModuleInstallStatusCodes.INSUFFICIENT_STORAGE -> ModelDownloadStatus.OutOfStorage
            ModuleInstallStatusCodes.METERED_NETWORK_NOT_ALLOWED, CommonStatusCodes.NETWORK_ERROR -> ModelDownloadStatus.NoNetwork
            ModuleInstallStatusCodes.MODULE_NOT_FOUND -> ModelDownloadStatus.ServerUnavailable
            ModuleInstallStatusCodes.UNKNOWN_MODULE, ModuleInstallStatusCodes.NOT_ALLOWED_MODULE -> ModelDownloadStatus.NotSupported
            in PLAY_SERVICES_UNUSABLE -> ModelDownloadStatus.NotSupported
            else -> ModelDownloadStatus.UnknownError
        }

    fun installFailure(error: Throwable): ModelDownloadStatus.Failure =
        when (error) {
            is ApiException -> installFailure(error.statusCode)
            else -> ModelDownloadStatus.UnknownError
        }

    /**
     * Whether Google Play services may accept the same install request a little later: an install that ended
     * with an unknown or internal error, such as a request it throttled right after boot (on a freshly booted
     * Play Store emulator that ended `STATE_FAILED` with error code 8, `INTERNAL_ERROR`). Refusals that waiting
     * cannot change are not transient: no storage, no network, a module that is unknown, not allowed or not
     * found, Play services that is missing or unusable, and a request that needs an account, a user action or
     * a different app. A cancelled install is not retried either, because a person may have cancelled it and
     * asking again would override that.
     */
    fun isTransientInstallFailure(
        installState: Int,
        errorCode: Int,
    ): Boolean = installState == STATE_FAILED && isTransientStatus(errorCode)

    /** Whether an exception from an install request is a Play services error that may pass; see the overload above. */
    fun isTransientInstallFailure(error: Throwable): Boolean = error is ApiException && isTransientStatus(error.statusCode)

    fun modelCapability(status: ModelDownloadStatus): Capability =
        when (status) {
            ModelDownloadStatus.Completed -> Capability.Available
            ModelDownloadStatus.NotSupported -> Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM)
            is ModelDownloadStatus.Failure -> Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED)
            else -> Capability.Preparing(status)
        }

    fun capabilities(
        playServicesAvailable: Boolean,
        model: Capability,
    ): SegmentationCapabilities {
        val promptAnything = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM)
        if (!playServicesAvailable) {
            val missing = Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING)
            return SegmentationCapabilities(autoSubjects = missing, pickSubject = missing, promptAnything = promptAnything)
        }
        return SegmentationCapabilities(autoSubjects = model, pickSubject = model, promptAnything = promptAnything)
    }

    fun segmentationError(error: Throwable): SegmentationError =
        when (error) {
            is MlKitException -> mlKitError(error.errorCode, error.message)
            is ApiException -> playServicesError(error.statusCode)
            else -> SegmentationError.Unexpected(error.message ?: error::class.simpleName ?: "Unknown failure")
        }

    fun mlKitError(
        errorCode: Int,
        message: String?,
    ): SegmentationError =
        when (errorCode) {
            MlKitException.UNAVAILABLE -> SegmentationError.ModelNotReady
            else -> SegmentationError.Unexpected(message ?: "ML Kit error $errorCode")
        }

    fun playServicesError(statusCode: Int): SegmentationError =
        when (statusCode) {
            in PLAY_SERVICES_UNUSABLE -> SegmentationError.PlayServicesMissing
            else -> SegmentationError.Unexpected("Google Play services error $statusCode")
        }

    private fun isTransientStatus(statusCode: Int): Boolean =
        when (statusCode) {
            in PLAY_SERVICES_UNUSABLE,
            ModuleInstallStatusCodes.INSUFFICIENT_STORAGE,
            ModuleInstallStatusCodes.METERED_NETWORK_NOT_ALLOWED,
            ModuleInstallStatusCodes.MODULE_NOT_FOUND,
            ModuleInstallStatusCodes.UNKNOWN_MODULE,
            ModuleInstallStatusCodes.NOT_ALLOWED_MODULE,
            CommonStatusCodes.NETWORK_ERROR,
            CommonStatusCodes.SIGN_IN_REQUIRED,
            CommonStatusCodes.INVALID_ACCOUNT,
            CommonStatusCodes.RESOLUTION_REQUIRED,
            CommonStatusCodes.DEVELOPER_ERROR,
            CommonStatusCodes.CANCELED,
            -> false

            else -> true
        }

    private fun confidenceToAlpha(confidence: Float): Int =
        if (confidence.isNaN()) 0 else (confidence.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
}
