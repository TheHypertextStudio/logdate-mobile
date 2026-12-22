package app.logdate.feature.stickers.segmentation

import app.logdate.client.media.audio.download.ModelDownloadStatus
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusCodes
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_CANCELED
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_DOWNLOADING
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_DOWNLOAD_PAUSED
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_FAILED
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_INSTALLING
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_PENDING
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState.STATE_UNKNOWN
import java.nio.FloatBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MlKitSegmentationMappingTest {
    @Test
    fun `places a subject mask at its offset in the image`() {
        val confidences = FloatBuffer.wrap(floatArrayOf(0f, 0.5f, 1f, 0.25f))

        val mask = MlKitSegmentationMapping.subjectMask(confidences, 1, 1, 2, 2, imageWidth = 4, imageHeight = 3)

        assertEquals(4, mask.width)
        assertEquals(3, mask.height)
        assertEquals(0, mask[1, 1])
        assertEquals(128, mask[2, 1])
        assertEquals(255, mask[1, 2])
        assertEquals(64, mask[2, 2])
        assertEquals(0, mask[0, 0])
        assertEquals(0, mask[3, 2])
    }

    @Test
    fun `clips a subject that reaches past the image`() {
        val confidences = FloatBuffer.wrap(floatArrayOf(1f, 1f, 1f, 1f))

        val mask = MlKitSegmentationMapping.subjectMask(confidences, 3, 0, 2, 2, imageWidth = 4, imageHeight = 1)

        assertEquals(255, mask[3, 0])
        assertEquals(1, mask.alpha.count { it.toInt() != 0 })
    }

    @Test
    fun `scores a subject by the confidence of its included pixels`() {
        val score = MlKitSegmentationMapping.subjectScore(FloatBuffer.wrap(floatArrayOf(0.2f, 0.6f, 1f)), count = 3)

        assertEquals(0.8f, score, 0.0001f)
        assertEquals(0f, MlKitSegmentationMapping.subjectScore(FloatBuffer.wrap(floatArrayOf(0.1f)), count = 1))
        assertEquals(0.8f, MlKitSegmentationMapping.subjectScore(FloatBuffer.wrap(floatArrayOf(Float.NaN, 0.6f, 1f)), count = 3), 0.0001f)
    }

    @Test
    fun `a NaN confidence leaves its pixel transparent`() {
        val confidences = FloatBuffer.wrap(floatArrayOf(Float.NaN, 1f, 1f, Float.NaN))

        val mask = MlKitSegmentationMapping.subjectMask(confidences, 0, 0, 2, 2, imageWidth = 2, imageHeight = 2)

        assertEquals(0, mask[0, 0])
        assertEquals(255, mask[1, 0])
        assertEquals(255, mask[0, 1])
        assertEquals(0, mask[1, 1])
    }

    @Test
    fun `a buffer shorter than the subject fills only the pixels it covers`() {
        val confidences = FloatBuffer.wrap(floatArrayOf(1f, 1f, 1f))

        val mask = MlKitSegmentationMapping.subjectMask(confidences, 0, 0, 2, 2, imageWidth = 2, imageHeight = 2)

        assertEquals(255, mask[0, 0])
        assertEquals(255, mask[1, 0])
        assertEquals(255, mask[0, 1])
        assertEquals(0, mask[1, 1])
    }

    @Test
    fun `a subject starting before the image is clipped at its top left`() {
        val confidences = FloatBuffer.wrap(floatArrayOf(1f, 0.5f, 0.25f, 1f))

        val mask = MlKitSegmentationMapping.subjectMask(confidences, -1, -1, 2, 2, imageWidth = 2, imageHeight = 2)

        assertEquals(255, mask[0, 0])
        assertEquals(1, mask.alpha.count { it.toInt() != 0 })
    }

    @Test
    fun `a confidence above one scores as one`() {
        val confidences = FloatBuffer.wrap(floatArrayOf(1.5f, 0.5f, Float.POSITIVE_INFINITY, 40f))

        assertEquals(0.875f, MlKitSegmentationMapping.subjectScore(confidences, count = 4), 0.0001f)
        assertEquals(1f, MlKitSegmentationMapping.subjectScore(FloatBuffer.wrap(floatArrayOf(Float.POSITIVE_INFINITY)), count = 1))
    }

    @Test
    fun `a negative confidence is not an included pixel`() {
        val confidences = FloatBuffer.wrap(floatArrayOf(Float.NEGATIVE_INFINITY, -3f, 0.6f))

        assertEquals(0.6f, MlKitSegmentationMapping.subjectScore(confidences, count = 3), 0.0001f)
    }

    @Test
    fun `maps install progress to download status`() {
        assertEquals(ModelDownloadStatus.Downloading(50, 200), status(STATE_DOWNLOADING, 50, 200))
        assertEquals(ModelDownloadStatus.Downloading(0, null), status(STATE_DOWNLOADING, null, null))
        assertEquals(ModelDownloadStatus.Downloading(10, null), status(STATE_DOWNLOADING, 10, 0))
        assertEquals(ModelDownloadStatus.Downloading(0, 100), status(STATE_PENDING, null, 100))
        assertEquals(ModelDownloadStatus.Downloading(30, 100), status(STATE_DOWNLOAD_PAUSED, 30, 100))
        assertEquals(ModelDownloadStatus.Extracting, status(STATE_INSTALLING, 100, 100))
        assertEquals(ModelDownloadStatus.Completed, status(STATE_COMPLETED, 100, 100))
        assertNull(status(STATE_UNKNOWN, null, null))
    }

    @Test
    fun `keeps install failures distinct`() {
        assertEquals(ModelDownloadStatus.OutOfStorage, status(STATE_FAILED, errorCode = ModuleInstallStatusCodes.INSUFFICIENT_STORAGE))
        assertEquals(ModelDownloadStatus.NoNetwork, status(STATE_FAILED, errorCode = ModuleInstallStatusCodes.METERED_NETWORK_NOT_ALLOWED))
        assertEquals(ModelDownloadStatus.NoNetwork, status(STATE_FAILED, errorCode = CommonStatusCodes.NETWORK_ERROR))
        assertEquals(ModelDownloadStatus.ServerUnavailable, status(STATE_FAILED, errorCode = ModuleInstallStatusCodes.MODULE_NOT_FOUND))
        assertEquals(ModelDownloadStatus.NotSupported, status(STATE_FAILED, errorCode = ModuleInstallStatusCodes.NOT_ALLOWED_MODULE))
        assertEquals(ModelDownloadStatus.UnknownError, status(STATE_FAILED, errorCode = 9999))
        assertEquals(ModelDownloadStatus.UnknownError, status(STATE_CANCELED))
        assertEquals(ModelDownloadStatus.UnknownError, MlKitSegmentationMapping.installFailure(IllegalStateException("boom")))
    }

    @Test
    fun `an install exception keeps the status code of its Play services error`() {
        val expected =
            mapOf(
                ModuleInstallStatusCodes.INSUFFICIENT_STORAGE to ModelDownloadStatus.OutOfStorage,
                ModuleInstallStatusCodes.METERED_NETWORK_NOT_ALLOWED to ModelDownloadStatus.NoNetwork,
                CommonStatusCodes.NETWORK_ERROR to ModelDownloadStatus.NoNetwork,
                ModuleInstallStatusCodes.MODULE_NOT_FOUND to ModelDownloadStatus.ServerUnavailable,
                ModuleInstallStatusCodes.UNKNOWN_MODULE to ModelDownloadStatus.NotSupported,
                ModuleInstallStatusCodes.NOT_ALLOWED_MODULE to ModelDownloadStatus.NotSupported,
                CommonStatusCodes.INTERNAL_ERROR to ModelDownloadStatus.UnknownError,
                99_999 to ModelDownloadStatus.UnknownError,
            )

        for ((code, status) in expected) {
            assertEquals(status, MlKitSegmentationMapping.installFailure(ApiException(Status(code))), "status code $code")
        }
    }

    @Test
    fun `Play services that cannot be used is an install that cannot happen on this device`() {
        for (code in unusablePlayServicesCodes) {
            assertEquals(ModelDownloadStatus.NotSupported, MlKitSegmentationMapping.installFailure(code), "status code $code")
            assertEquals(ModelDownloadStatus.NotSupported, status(STATE_FAILED, errorCode = code), "failed install with error code $code")
            assertEquals(
                ModelDownloadStatus.NotSupported,
                MlKitSegmentationMapping.installFailure(ApiException(Status(code))),
                "exception with status code $code",
            )
            assertFalse(MlKitSegmentationMapping.isTransientInstallFailure(STATE_FAILED, code), "failed install with error code $code")
            assertFalse(MlKitSegmentationMapping.isTransientInstallFailure(ApiException(Status(code))), "status code $code")
        }
    }

    @Test
    fun `unknown and internal Play services errors are worth another install attempt`() {
        val codes =
            listOf(
                CommonStatusCodes.INTERNAL_ERROR,
                CommonStatusCodes.ERROR,
                CommonStatusCodes.TIMEOUT,
                CommonStatusCodes.INTERRUPTED,
                0,
                99_999,
            )

        for (code in codes) {
            assertTrue(MlKitSegmentationMapping.isTransientInstallFailure(STATE_FAILED, code), "failed install with error code $code")
            assertTrue(MlKitSegmentationMapping.isTransientInstallFailure(ApiException(Status(code))), "status code $code")
        }
    }

    @Test
    fun `a cancelled install is not retried because a person may have cancelled it`() {
        assertFalse(MlKitSegmentationMapping.isTransientInstallFailure(STATE_CANCELED, 0))
        assertFalse(MlKitSegmentationMapping.isTransientInstallFailure(STATE_CANCELED, CommonStatusCodes.INTERNAL_ERROR))
    }

    @Test
    fun `refusals that waiting cannot change are not retried`() {
        val codes =
            listOf(
                ModuleInstallStatusCodes.INSUFFICIENT_STORAGE,
                ModuleInstallStatusCodes.METERED_NETWORK_NOT_ALLOWED,
                ModuleInstallStatusCodes.MODULE_NOT_FOUND,
                ModuleInstallStatusCodes.UNKNOWN_MODULE,
                ModuleInstallStatusCodes.NOT_ALLOWED_MODULE,
                CommonStatusCodes.NETWORK_ERROR,
                CommonStatusCodes.API_NOT_CONNECTED,
                CommonStatusCodes.SIGN_IN_REQUIRED,
                CommonStatusCodes.INVALID_ACCOUNT,
                CommonStatusCodes.RESOLUTION_REQUIRED,
                CommonStatusCodes.DEVELOPER_ERROR,
                CommonStatusCodes.CANCELED,
                ConnectionResult.SERVICE_MISSING,
                ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED,
                ConnectionResult.SERVICE_DISABLED,
                ConnectionResult.SERVICE_INVALID,
            )

        for (code in codes) {
            assertFalse(MlKitSegmentationMapping.isTransientInstallFailure(STATE_FAILED, code), "failed install with error code $code")
            assertFalse(MlKitSegmentationMapping.isTransientInstallFailure(ApiException(Status(code))), "status code $code")
        }
    }

    @Test
    fun `only failed installs and Play services exceptions can be retried`() {
        for (state in listOf(
            STATE_UNKNOWN,
            STATE_PENDING,
            STATE_DOWNLOADING,
            STATE_DOWNLOAD_PAUSED,
            STATE_INSTALLING,
            STATE_COMPLETED,
            STATE_CANCELED,
        )) {
            assertFalse(MlKitSegmentationMapping.isTransientInstallFailure(state, CommonStatusCodes.INTERNAL_ERROR), "install state $state")
        }
        assertFalse(MlKitSegmentationMapping.isTransientInstallFailure(IllegalStateException("not from Play services")))
    }

    @Test
    fun `maps download status to the model capability`() {
        assertEquals(Capability.Available, MlKitSegmentationMapping.modelCapability(ModelDownloadStatus.Completed))
        assertEquals(
            Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED),
            MlKitSegmentationMapping.modelCapability(ModelDownloadStatus.NoNetwork),
        )
        assertEquals(
            Capability.Preparing(ModelDownloadStatus.Downloading(1, 2)),
            MlKitSegmentationMapping.modelCapability(ModelDownloadStatus.Downloading(1, 2)),
        )
    }

    @Test
    fun `an install that cannot happen here is not offered again`() {
        assertEquals(
            Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
            MlKitSegmentationMapping.modelCapability(ModelDownloadStatus.NotSupported),
        )
        for (failure in listOf(
            ModelDownloadStatus.OutOfStorage,
            ModelDownloadStatus.ServerUnavailable,
            ModelDownloadStatus.ArchiveCorrupt,
            ModelDownloadStatus.UnknownError,
        )) {
            assertEquals(
                Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED),
                MlKitSegmentationMapping.modelCapability(failure),
                "failure $failure",
            )
        }
    }

    @Test
    fun `missing play services removes only the automatic tools`() {
        val capabilities = MlKitSegmentationMapping.capabilities(playServicesAvailable = false, model = Capability.Available)

        assertEquals(Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING), capabilities.autoSubjects)
        assertEquals(Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING), capabilities.pickSubject)
        assertEquals(Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM), capabilities.promptAnything)
        assertTrue(capabilities.canCreate)
    }

    @Test
    fun `with play services both subject tools follow the model`() {
        val preparing = Capability.Preparing(ModelDownloadStatus.Idle)

        val capabilities = MlKitSegmentationMapping.capabilities(playServicesAvailable = true, model = preparing)

        assertEquals(preparing, capabilities.autoSubjects)
        assertEquals(preparing, capabilities.pickSubject)
        assertEquals(Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM), capabilities.promptAnything)
        assertTrue(capabilities.canCreate)
    }

    @Test
    fun `a model still downloading is not no subject`() {
        assertEquals(SegmentationError.ModelNotReady, MlKitSegmentationMapping.mlKitError(14, "Waiting for the module"))
        assertEquals(SegmentationError.Unexpected("bad input"), MlKitSegmentationMapping.mlKitError(3, "bad input"))
        assertEquals(SegmentationError.Unexpected("ML Kit error 13"), MlKitSegmentationMapping.mlKitError(13, null))
    }

    @Test
    fun `play services problems map to play services missing`() {
        unusablePlayServicesCodes.forEach { code ->
            assertEquals(SegmentationError.PlayServicesMissing, MlKitSegmentationMapping.playServicesError(code), "code $code")
        }
        assertEquals(
            SegmentationError.Unexpected("Google Play services error 8"),
            MlKitSegmentationMapping.playServicesError(CommonStatusCodes.INTERNAL_ERROR),
        )
    }

    @Test
    fun `a Play services exception maps by its status code`() {
        for (code in unusablePlayServicesCodes) {
            assertEquals(
                SegmentationError.PlayServicesMissing,
                MlKitSegmentationMapping.segmentationError(ApiException(Status(code))),
                "status code $code",
            )
        }
        assertEquals(
            SegmentationError.Unexpected("Google Play services error 8"),
            MlKitSegmentationMapping.segmentationError(ApiException(Status(CommonStatusCodes.INTERNAL_ERROR))),
        )
    }

    @Test
    fun `other failures keep their message`() {
        assertEquals(
            SegmentationError.Unexpected("boom"),
            MlKitSegmentationMapping.segmentationError(IllegalStateException("boom")),
        )
    }

    private val unusablePlayServicesCodes =
        listOf(
            ConnectionResult.SERVICE_MISSING,
            ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED,
            ConnectionResult.SERVICE_DISABLED,
            ConnectionResult.SERVICE_INVALID,
            CommonStatusCodes.API_NOT_CONNECTED,
        )

    private fun status(
        state: Int,
        bytes: Long? = null,
        total: Long? = null,
        errorCode: Int = 0,
    ): ModelDownloadStatus? = MlKitSegmentationMapping.installStatus(state, bytes, total, errorCode)
}
