package app.logdate.feature.stickers.segmentation

import android.content.Context
import app.logdate.client.media.audio.download.ModelDownloadStatus
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleAvailabilityResponse
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallClient
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallResponse
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusCodes
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import io.github.aakira.napier.Antilog
import io.github.aakira.napier.LogLevel
import io.github.aakira.napier.Napier
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class MlKitSegmentationEngineTest {
    private val context = mockk<Context>()
    private val availability = mockk<GoogleApiAvailability>()
    private val installClient = mockk<ModuleInstallClient>()
    private val segmenter = mockk<SubjectSegmenter>()
    private val requestedOptions = mutableListOf<SubjectSegmenterOptions>()
    private var segmentersClosed = 0
    private val logged = mutableListOf<String>()
    private val antilog =
        object : Antilog() {
            override fun performLog(
                priority: LogLevel,
                tag: String?,
                throwable: Throwable?,
                message: String?,
            ) {
                message?.let(logged::add)
            }
        }

    @BeforeTest
    fun setUp() {
        mockkStatic(GoogleApiAvailability::class, ModuleInstall::class, SubjectSegmentation::class)
        every { GoogleApiAvailability.getInstance() } returns availability
        every { ModuleInstall.getClient(any<Context>()) } returns installClient
        every { SubjectSegmentation.getClient(capture(requestedOptions)) } returns segmenter
        every { segmenter.close() } answers { segmentersClosed++ }
        every { installClient.unregisterListener(any()) } returns Tasks.forResult(true)
        playServices(ConnectionResult.SUCCESS)
        stubInputImages()
        Napier.base(antilog)
    }

    @AfterTest
    fun tearDown() {
        Napier.takeLogarithm(antilog)
        unmockkAll()
    }

    @Test
    fun `both subject tools start out preparing while Play services is present`() {
        val engine = engine()

        val preparing = Capability.Preparing(ModelDownloadStatus.Idle)
        assertEquals(preparing, engine.capabilities.value.autoSubjects)
        assertEquals(preparing, engine.capabilities.value.pickSubject)
        assertEquals(Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM), engine.capabilities.value.promptAnything)
        assertEquals(true, engine.capabilities.value.canCreate)
        verify(exactly = 0) { ModuleInstall.getClient(any<Context>()) }
    }

    @Test
    fun `missing Play services removes the subject tools and prepare ends as unsupported`() =
        runTest {
            playServices(ConnectionResult.SERVICE_MISSING)
            val engine = engine()
            val missing = Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING)

            assertEquals(missing, engine.capabilities.value.autoSubjects)
            assertEquals(missing, engine.capabilities.value.pickSubject)
            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.NotSupported), engine.prepare().toList())
            verify(exactly = 0) { ModuleInstall.getClient(any<Context>()) }
        }

    @Test
    fun `prepare completes at once when the model is already installed`() =
        runTest {
            modelAvailable(true)
            val engine = engine()

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.Completed), engine.prepare().toList())
            assertEquals(Capability.Available, engine.capabilities.value.autoSubjects)
            assertEquals(Capability.Available, engine.capabilities.value.pickSubject)
            verify(exactly = 0) { installClient.installModules(any()) }
            assertNoSegmenterLeftOpen()
        }

    @Test
    fun `prepare installs the model, reports its progress and publishes each step`() =
        runTest {
            modelAvailable(false)
            val engine = engine()
            val published = mutableListOf<Capability>()
            every { installClient.installModules(any()) } answers {
                val listener = firstArg<ModuleInstallRequest>().installListener()
                published += engine.capabilities.value.autoSubjects
                listener.send(InstallState.STATE_PENDING)
                listener.send(InstallState.STATE_DOWNLOADING, downloaded = 100L, total = 400L)
                published += engine.capabilities.value.autoSubjects
                listener.send(InstallState.STATE_INSTALLING)
                listener.send(InstallState.STATE_COMPLETED)
                Tasks.forResult(installStarted())
            }

            val statuses = engine.prepare().toList()

            assertEquals(
                listOf(
                    ModelDownloadStatus.Downloading(bytesDownloaded = 0L, totalBytes = null),
                    ModelDownloadStatus.Downloading(bytesDownloaded = 100L, totalBytes = 400L),
                    ModelDownloadStatus.Extracting,
                    ModelDownloadStatus.Completed,
                ),
                statuses,
            )
            assertEquals(
                listOf(
                    Capability.NeedsDownload(bytes = null),
                    Capability.Preparing(ModelDownloadStatus.Downloading(bytesDownloaded = 100L, totalBytes = 400L)),
                ),
                published,
            )
            assertEquals(Capability.Available, engine.capabilities.value.autoSubjects)
            verify(exactly = 1) { installClient.unregisterListener(any()) }
            assertNoSegmenterLeftOpen()
        }

    @Test
    fun `a failed install leaves the tools unavailable and collecting again retries`() =
        runTest {
            modelAvailable(false)
            val engine = engine()
            every { installClient.installModules(any()) } answers {
                firstArg<ModuleInstallRequest>().installListener().send(
                    InstallState.STATE_FAILED,
                    error = ModuleInstallStatusCodes.INSUFFICIENT_STORAGE,
                )
                Tasks.forResult(installStarted())
            }

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.OutOfStorage), engine.prepare().toList())
            val failed = Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED)
            assertEquals(failed, engine.capabilities.value.autoSubjects)
            assertEquals(failed, engine.capabilities.value.pickSubject)

            every { installClient.installModules(any()) } returns Tasks.forResult(installAlreadyComplete())

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.Completed), engine.prepare().toList())
            assertEquals(Capability.Available, engine.capabilities.value.autoSubjects)
            assertNoSegmenterLeftOpen()
        }

    @Test
    fun `an install request Play services rejects maps through the install failure codes`() =
        runTest {
            modelAvailable(false)
            val engine = engine()
            every { installClient.installModules(any()) } returns
                Tasks.forException(ApiException(Status(ModuleInstallStatusCodes.INSUFFICIENT_STORAGE)))

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.OutOfStorage), engine.prepare().toList())
            assertEquals(
                Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED),
                engine.capabilities.value.autoSubjects,
            )
            verify(exactly = 1) { installClient.unregisterListener(any()) }
            assertNoSegmenterLeftOpen()
        }

    @Test
    fun `an install this device cannot do leaves both subject tools unsupported rather than retryable`() =
        runTest {
            modelAvailable(false)
            val engine = engine()
            every { installClient.installModules(any()) } returns
                Tasks.forException(ApiException(Status(ModuleInstallStatusCodes.NOT_ALLOWED_MODULE)))

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.NotSupported), engine.prepare().toList())

            val unsupported = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM)
            assertEquals(unsupported, engine.capabilities.value.autoSubjects)
            assertEquals(unsupported, engine.capabilities.value.pickSubject)
        }

    @Test
    fun `Play services that cannot be used fails the availability check as unsupported`() =
        runTest {
            every { installClient.areModulesAvailable(segmenter) } returns
                Tasks.forException(ApiException(Status(CommonStatusCodes.API_NOT_CONNECTED)))
            val engine = engine()

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.NotSupported), engine.prepare().toList())

            assertEquals(
                Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
                engine.capabilities.value.autoSubjects,
            )
            verify(exactly = 0) { installClient.installModules(any()) }
        }

    @Test
    fun `a failed availability check ends prepare with its mapped failure`() =
        runTest {
            every { installClient.areModulesAvailable(segmenter) } returns
                Tasks.forException(ApiException(Status(CommonStatusCodes.NETWORK_ERROR)))

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.NoNetwork), engine().prepare().toList())
            verify(exactly = 0) { installClient.installModules(any()) }
            assertNoSegmenterLeftOpen()
        }

    @Test
    fun `an install that never reports a result ends as an unknown error`() =
        runTest {
            modelAvailable(false)
            val engine = engine()
            every { installClient.installModules(any()) } returns Tasks.forResult(installStarted())

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.UnknownError), engine.prepare().toList())
            assertEquals(
                Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED),
                engine.capabilities.value.autoSubjects,
            )
            assertEquals(10.minutes.inWholeMilliseconds, testScheduler.currentTime)
            verify(exactly = 1) { installClient.installModules(any()) }
        }

    @Test
    fun `a transient install failure is retried after a pause and the tools never read as failed`() =
        runTest {
            modelAvailable(false)
            val engine = engine()
            val published = mutableListOf<Capability>()
            val starts =
                installAttempts(
                    { it.send(InstallState.STATE_FAILED, error = CommonStatusCodes.INTERNAL_ERROR) },
                    { it.send(InstallState.STATE_COMPLETED) },
                    onAttempt = { published += engine.capabilities.value.autoSubjects },
                )

            val statuses = engine.prepare().toList()

            assertEquals(
                listOf(ModelDownloadStatus.Downloading(bytesDownloaded = 0L, totalBytes = null), ModelDownloadStatus.Completed),
                statuses,
            )
            assertEquals(listOf(0L, 10.seconds.inWholeMilliseconds), starts)
            assertEquals(
                listOf(
                    Capability.NeedsDownload(bytes = null),
                    Capability.Preparing(ModelDownloadStatus.Downloading(bytesDownloaded = 0L, totalBytes = null)),
                ),
                published,
            )
            assertEquals(Capability.Available, engine.capabilities.value.autoSubjects)
            assertNoSegmenterLeftOpen()
        }

    @Test
    fun `the pauses between install attempts grow and the last failure is reported`() =
        runTest {
            modelAvailable(false)
            val engine = engine()
            val starts =
                installAttempts(
                    { it.send(InstallState.STATE_FAILED, error = CommonStatusCodes.INTERNAL_ERROR) },
                    { it.send(InstallState.STATE_FAILED, error = CommonStatusCodes.ERROR) },
                    { it.send(InstallState.STATE_FAILED, error = CommonStatusCodes.TIMEOUT) },
                    { it.send(InstallState.STATE_FAILED, error = CommonStatusCodes.INTERNAL_ERROR) },
                )

            val statuses = engine.prepare().toList()

            val waiting = ModelDownloadStatus.Downloading(bytesDownloaded = 0L, totalBytes = null)
            assertEquals(listOf(waiting, waiting, waiting, ModelDownloadStatus.UnknownError), statuses)
            assertEquals(listOf(0L, 10_000L, 30_000L, 60_000L), starts)
            assertEquals(
                Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED),
                engine.capabilities.value.autoSubjects,
            )
            verify(exactly = 4) { installClient.unregisterListener(any()) }
            assertNoSegmenterLeftOpen()
        }

    @Test
    fun `an install request that fails with an internal Play services error is retried`() =
        runTest {
            modelAvailable(false)
            val starts = mutableListOf<Long>()
            val responses =
                listOf(
                    Tasks.forException<ModuleInstallResponse>(ApiException(Status(CommonStatusCodes.INTERNAL_ERROR))),
                    Tasks.forResult(installAlreadyComplete()),
                )
            every { installClient.installModules(any()) } answers {
                starts += testScheduler.currentTime
                responses[starts.size - 1]
            }

            val statuses = engine().prepare().toList()

            assertEquals(
                listOf(ModelDownloadStatus.Downloading(bytesDownloaded = 0L, totalBytes = null), ModelDownloadStatus.Completed),
                statuses,
            )
            assertEquals(listOf(0L, 10_000L), starts)
        }

    @Test
    fun `the model is checked again before each attempt, so one that arrived meanwhile ends the retries`() =
        runTest {
            val engine = engine()
            every { installClient.areModulesAvailable(segmenter) } returnsMany
                listOf(
                    Tasks.forResult(ModuleAvailabilityResponse(false, 0)),
                    Tasks.forResult(ModuleAvailabilityResponse(true, 0)),
                )
            val starts = installAttempts({ it.send(InstallState.STATE_FAILED, error = CommonStatusCodes.INTERNAL_ERROR) })

            val statuses = engine.prepare().toList()

            assertEquals(
                listOf(ModelDownloadStatus.Downloading(bytesDownloaded = 0L, totalBytes = null), ModelDownloadStatus.Completed),
                statuses,
            )
            assertEquals(listOf(0L), starts)
            assertEquals(Capability.Available, engine.capabilities.value.autoSubjects)
        }

    @Test
    fun `refusals that waiting cannot change fail at once without a retry`() =
        runTest {
            modelAvailable(false)
            val refusals =
                listOf(
                    ModuleInstallStatusCodes.INSUFFICIENT_STORAGE to ModelDownloadStatus.OutOfStorage,
                    ModuleInstallStatusCodes.METERED_NETWORK_NOT_ALLOWED to ModelDownloadStatus.NoNetwork,
                    ModuleInstallStatusCodes.MODULE_NOT_FOUND to ModelDownloadStatus.ServerUnavailable,
                    ModuleInstallStatusCodes.UNKNOWN_MODULE to ModelDownloadStatus.NotSupported,
                    ModuleInstallStatusCodes.NOT_ALLOWED_MODULE to ModelDownloadStatus.NotSupported,
                    CommonStatusCodes.SIGN_IN_REQUIRED to ModelDownloadStatus.UnknownError,
                    CommonStatusCodes.INVALID_ACCOUNT to ModelDownloadStatus.UnknownError,
                    CommonStatusCodes.RESOLUTION_REQUIRED to ModelDownloadStatus.UnknownError,
                    CommonStatusCodes.DEVELOPER_ERROR to ModelDownloadStatus.UnknownError,
                )

            for ((code, expected) in refusals) {
                val starts = installAttempts({ it.send(InstallState.STATE_FAILED, error = code) })

                assertEquals(listOf<ModelDownloadStatus>(expected), engine().prepare().toList(), "error code $code")
                assertEquals(1, starts.size, "error code $code")
            }
            val rejections =
                listOf(
                    CommonStatusCodes.NETWORK_ERROR to ModelDownloadStatus.NoNetwork,
                    CommonStatusCodes.API_NOT_CONNECTED to ModelDownloadStatus.NotSupported,
                    ConnectionResult.SERVICE_DISABLED to ModelDownloadStatus.NotSupported,
                    CommonStatusCodes.SIGN_IN_REQUIRED to ModelDownloadStatus.UnknownError,
                    CommonStatusCodes.INVALID_ACCOUNT to ModelDownloadStatus.UnknownError,
                    CommonStatusCodes.RESOLUTION_REQUIRED to ModelDownloadStatus.UnknownError,
                    CommonStatusCodes.DEVELOPER_ERROR to ModelDownloadStatus.UnknownError,
                    CommonStatusCodes.CANCELED to ModelDownloadStatus.UnknownError,
                )
            for ((code, expected) in rejections) {
                var requests = 0
                every { installClient.installModules(any()) } answers {
                    requests++
                    Tasks.forException(ApiException(Status(code)))
                }

                assertEquals(listOf<ModelDownloadStatus>(expected), engine().prepare().toList(), "status code $code")
                assertEquals(1, requests, "status code $code")
            }
            assertEquals(0L, testScheduler.currentTime)
        }

    @Test
    fun `a cancelled install fails at once and is only repeated when the person asks again`() =
        runTest {
            modelAvailable(false)
            val engine = engine()
            val starts = installAttempts({ it.send(InstallState.STATE_CANCELED) })

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.UnknownError), engine.prepare().toList())

            assertEquals(listOf(0L), starts)
            assertEquals(0L, testScheduler.currentTime)
            assertEquals(
                Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED),
                engine.capabilities.value.autoSubjects,
            )

            installAttempts({ it.send(InstallState.STATE_COMPLETED) })

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.Completed), engine.prepare().toList())
            assertEquals(Capability.Available, engine.capabilities.value.autoSubjects)
        }

    @Test
    fun `cancelling prepare while it waits to retry stops the retries and publishes no failure`() =
        runTest {
            modelAvailable(false)
            val engine = engine()
            val starts = installAttempts({ it.send(InstallState.STATE_FAILED, error = CommonStatusCodes.INTERNAL_ERROR) })
            val collecting = launch { engine.prepare().collect {} }
            runCurrent()

            collecting.cancelAndJoin()
            advanceTimeBy(5.minutes)
            runCurrent()

            assertEquals(listOf(0L), starts)
            assertEquals(
                Capability.Preparing(ModelDownloadStatus.Downloading(bytesDownloaded = 0L, totalBytes = null)),
                engine.capabilities.value.autoSubjects,
            )
            verify(exactly = 1) { installClient.unregisterListener(any()) }
            assertNoSegmenterLeftOpen()
        }

    @Test
    fun `an install that ends failed or cancelled logs Play services' codes`() =
        runTest {
            modelAvailable(false)
            installAttempts(
                { it.send(InstallState.STATE_FAILED, error = CommonStatusCodes.INTERNAL_ERROR) },
                { it.send(InstallState.STATE_COMPLETED) },
            )
            engine().prepare().toList()
            installAttempts({ it.send(InstallState.STATE_CANCELED) })
            engine().prepare().toList()

            assertTrue(logged.any { "FAILED" in it && "error code ${CommonStatusCodes.INTERNAL_ERROR}" in it }, logged.toString())
            assertTrue(logged.any { "CANCELED" in it && "error code 0" in it }, logged.toString())
        }

    @Test
    fun `an install request Play services rejects logs its status code`() =
        runTest {
            modelAvailable(false)
            every { installClient.installModules(any()) } returns
                Tasks.forException(ApiException(Status(ModuleInstallStatusCodes.INSUFFICIENT_STORAGE)))

            engine().prepare().toList()

            assertTrue(logged.any { "status code ${ModuleInstallStatusCodes.INSUFFICIENT_STORAGE}" in it }, logged.toString())
        }

    @Test
    fun `cancelling prepare during the install publishes no failure and releases the listener`() =
        runTest {
            modelAvailable(false)
            val engine = engine()
            every { installClient.installModules(any()) } returns Tasks.forResult(installStarted())
            val collecting = launch { engine.prepare().collect {} }
            runCurrent()

            collecting.cancelAndJoin()

            assertEquals(Capability.NeedsDownload(bytes = null), engine.capabilities.value.autoSubjects)
            verify(exactly = 1) { installClient.unregisterListener(any()) }
            assertNoSegmenterLeftOpen()

            every { installClient.installModules(any()) } returns Tasks.forResult(installAlreadyComplete())

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.Completed), engine.prepare().toList())
        }

    @Test
    fun `cancelling prepare during the availability check publishes no failure`() =
        runTest {
            every { installClient.areModulesAvailable(segmenter) } returns TaskCompletionSource<ModuleAvailabilityResponse>().task
            val engine = engine()
            val collecting = launch { engine.prepare().collect {} }
            runCurrent()

            collecting.cancelAndJoin()

            assertEquals(Capability.Preparing(ModelDownloadStatus.Idle), engine.capabilities.value.autoSubjects)
            verify(exactly = 0) { installClient.installModules(any()) }
            assertNoSegmenterLeftOpen()
        }

    @Test
    fun `the segmenter finds every subject with its confidence mask`() =
        runTest {
            modelAvailable(true)

            engine().prepare().toList()

            val subjects =
                SubjectSegmenterOptions.SubjectResultOptions
                    .Builder()
                    .enableConfidenceMask()
                    .build()
            val expected = SubjectSegmenterOptions.Builder().enableMultipleSubjects(subjects).build()
            assertEquals(listOf(expected), requestedOptions)
        }

    @Test
    fun `a segmenter that cannot be created ends prepare as a failure and leaves nothing open`() =
        runTest {
            every { SubjectSegmentation.getClient(any()) } throws IllegalStateException("ML Kit is not initialized")

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.UnknownError), engine().prepare().toList())
            verify(exactly = 0) { installClient.areModulesAvailable(any()) }
        }

    @Test
    fun `a transient availability failure later does not demote a model that was installed`() =
        runTest {
            modelAvailable(true)
            val engine = engine()
            engine.prepare().toList()
            every { installClient.areModulesAvailable(segmenter) } returns
                Tasks.forException(ApiException(Status(CommonStatusCodes.NETWORK_ERROR)))

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.NoNetwork), engine.prepare().toList())
            assertEquals(Capability.Available, engine.capabilities.value.autoSubjects)
            assertEquals(Capability.Available, engine.capabilities.value.pickSubject)
            assertNoSegmenterLeftOpen()
        }

    @Test
    fun `a model that is no longer installed is demoted when it cannot be installed again`() =
        runTest {
            modelAvailable(true)
            val engine = engine()
            engine.prepare().toList()
            modelAvailable(false)
            every { installClient.installModules(any()) } returns
                Tasks.forException(ApiException(Status(ModuleInstallStatusCodes.INSUFFICIENT_STORAGE)))

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.OutOfStorage), engine.prepare().toList())
            assertEquals(
                Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED),
                engine.capabilities.value.autoSubjects,
            )
        }

    @Test
    fun `Play services is checked again on every prepare`() =
        runTest {
            modelAvailable(true)
            playServices(ConnectionResult.SERVICE_MISSING)
            val engine = engine()
            val missing = Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING)
            assertEquals(missing, engine.capabilities.value.autoSubjects)
            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.NotSupported), engine.prepare().toList())

            playServices(ConnectionResult.SUCCESS)

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.Completed), engine.prepare().toList())
            assertEquals(Capability.Available, engine.capabilities.value.autoSubjects)

            playServices(ConnectionResult.SERVICE_DISABLED)

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.NotSupported), engine.prepare().toList())
            assertEquals(missing, engine.capabilities.value.autoSubjects)
            assertEquals(missing, engine.capabilities.value.pickSubject)
        }

    @Test
    fun `subjects are not detected until prepare has completed, and ML Kit is not touched before`() =
        runTest {
            val session = engine().session(testBitmap(width = 4, height = 4))

            assertEquals(SegmentationError.ModelNotReady, session.subjects().segmentationError())
            assertEquals(SegmentationError.ModelNotReady, session.pick(NormalizedPoint(0.5f, 0.5f)).segmentationError())
            verify(exactly = 0) { segmenter.process(any<InputImage>()) }
            verify(exactly = 0) { ModuleInstall.getClient(any<Context>()) }
            assertEquals(emptyList(), requestedOptions)
        }

    @Test
    fun `subjects are detected once prepare has completed`() =
        runTest {
            modelAvailable(true)
            every { segmenter.process(any<InputImage>()) } returns Tasks.forResult(testResult(solidSubject()))
            val engine = engine()
            val session = engine.session(testBitmap(width = 4, height = 4))
            assertEquals(SegmentationError.ModelNotReady, session.subjects().segmentationError())

            engine.prepare().toList()

            assertEquals(listOf(0), session.subjects().getOrThrow().map { it.id })
            verify(exactly = 1) { segmenter.process(any<InputImage>()) }
        }

    @Test
    fun `each session has its own segmenter, closed with the session, and prepare leaves none open`() =
        runTest {
            modelAvailable(true)
            every { segmenter.process(any<InputImage>()) } returns Tasks.forResult(testResult(solidSubject()))
            val engine = engine()
            engine.prepare().toList()
            assertNoSegmenterLeftOpen()
            val first = engine.session(testBitmap(width = 4, height = 4))
            val second = engine.session(testBitmap(width = 4, height = 4))
            first.subjects().getOrThrow()
            second.subjects().getOrThrow()

            assertEquals(3, requestedOptions.size)
            assertEquals(1, segmentersClosed)

            first.close()

            assertEquals(2, segmentersClosed)

            second.close()

            assertEquals(3, segmentersClosed)
        }

    @Test
    fun `subjects are not detected after a failed prepare`() =
        runTest {
            every { installClient.areModulesAvailable(segmenter) } returns
                Tasks.forException(ApiException(Status(CommonStatusCodes.NETWORK_ERROR)))
            val engine = engine()
            val session = engine.session(testBitmap(width = 4, height = 4))
            engine.prepare().toList()

            assertEquals(SegmentationError.ModelNotReady, session.subjects().segmentationError())
            verify(exactly = 0) { segmenter.process(any<InputImage>()) }
        }

    @Test
    fun `missing Play services is reported before the model is considered`() =
        runTest {
            playServices(ConnectionResult.SERVICE_MISSING)
            val session = engine().session(testBitmap(width = 4, height = 4))

            assertEquals(SegmentationError.PlayServicesMissing, session.subjects().segmentationError())
            verify(exactly = 0) { segmenter.process(any<InputImage>()) }
            verify(exactly = 0) { ModuleInstall.getClient(any<Context>()) }
            assertEquals(emptyList(), requestedOptions)
        }

    @Test
    fun `a photo in LogDate's own scheme that names no file fails to decode without reaching the content resolver`() =
        runTest {
            val engine = MlKitSegmentationEngine(context, mediaFilePath = { null })

            val result = engine.open("logdate-media://nowhere/photo.jpg")

            assertEquals(SegmentationError.DecodeFailed, assertIs<OpenResult.Failed>(result).error)
            verify(exactly = 0) { availability.isGooglePlayServicesAvailable(any<Context>()) }
        }

    /** Every segmenter the engine created while preparing has been closed again. */
    private fun assertNoSegmenterLeftOpen() {
        assertEquals(requestedOptions.size, segmentersClosed)
        assertTrue(requestedOptions.isNotEmpty())
    }

    private fun engine(): MlKitSegmentationEngine = MlKitSegmentationEngine(context, mediaFilePath = { null })

    private fun solidSubject() = testSubject(startX = 1, startY = 1, width = 2, height = 2, confidences = FloatArray(4) { 0.9f })

    private fun playServices(connectionResult: Int) {
        every { availability.isGooglePlayServicesAvailable(any<Context>()) } returns connectionResult
    }

    private fun modelAvailable(available: Boolean) {
        every { installClient.areModulesAvailable(segmenter) } returns
            Tasks.forResult(ModuleAvailabilityResponse(available, 0))
    }

    /**
     * Answers successive `installModules` calls, each by running the next of [attempts] against the request's
     * listener (the last one repeats), after [onAttempt]. Returns the virtual time at which each call arrived.
     */
    private fun TestScope.installAttempts(
        vararg attempts: (InstallStatusListener) -> Unit,
        onAttempt: () -> Unit = {},
    ): List<Long> {
        val starts = mutableListOf<Long>()
        every { installClient.installModules(any()) } answers {
            onAttempt()
            val attempt = attempts[minOf(starts.size, attempts.lastIndex)]
            starts += testScheduler.currentTime
            attempt(firstArg<ModuleInstallRequest>().installListener())
            Tasks.forResult(installStarted())
        }
        return starts
    }

    private fun installStarted() = ModuleInstallResponse(SESSION_ID)

    /** Play services answers with session 0 when it has nothing left to install. */
    private fun installAlreadyComplete() = ModuleInstallResponse(0)

    private fun ModuleInstallRequest.installListener(): InstallStatusListener = checkNotNull(listener)

    private fun InstallStatusListener.send(
        state: Int,
        downloaded: Long? = null,
        total: Long? = null,
        error: Int = 0,
    ) = onInstallStatusUpdated(ModuleInstallStatusUpdate(SESSION_ID, state, downloaded, total, error))

    private companion object {
        const val SESSION_ID = 7
    }
}
