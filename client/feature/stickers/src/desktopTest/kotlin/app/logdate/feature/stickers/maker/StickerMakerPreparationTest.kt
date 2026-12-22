package app.logdate.feature.stickers.maker

import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.feature.stickers.segmentation.Capability
import app.logdate.feature.stickers.segmentation.FakeSegmentationSession
import app.logdate.feature.stickers.segmentation.FakeStickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.OpenResult
import app.logdate.feature.stickers.segmentation.UnavailableReason
import app.logdate.feature.stickers.segmentation.fakeSubject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

private const val PHOTO = "file:///photos/lake.jpg"

/** What the maker shows while the subject finder gets ready, and when getting ready fails. */
@OptIn(ExperimentalCoroutinesApi::class)
class StickerMakerPreparationTest {
    private val dispatcher = StandardTestDispatcher()
    private val engine = FakeStickerSegmentationEngine()
    private val session = FakeSegmentationSession(width = 8, height = 8)
    private val subject = fakeSubject(id = 1, width = 8, height = 8) { x, y -> x in 2..5 && y in 2..5 }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        engine.openHandler = { OpenResult.Opened(session) }
        session.cutoutHandler = { mask, _ -> Result.success(fixedCutout(mask)) }
        session.subjectsResult = Result.success(listOf(subject))
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() =
        StickerMakerViewModel(
            sourceUri = PHOTO,
            sourceNoteId = null,
            engine = engine,
            saver =
                StickerSaver(RecordingMediaManager(), FakeStickerRepository(), FakeNotesRepository(), dispatcher),
            computeDispatcher = dispatcher,
        )

    @Test
    fun `a slow subject search shows its progress until it ends`() =
        runTest(dispatcher) {
            val search = CompletableDeferred<Unit>()
            session.subjectsGate = search
            val viewModel = viewModel()

            advanceUntilIdle()

            assertEquals(StickerMakerState.Preparing(PreparingStep.FindingSubjects), viewModel.state.value)

            search.complete(Unit)
            advanceUntilIdle()

            assertIs<StickerMakerState.Styling>(viewModel.state.value)
        }

    @Test
    fun `trying again after a failed download reuses the open photo`() =
        runTest(dispatcher) {
            engine.mutableCapabilities.value =
                FakeStickerSegmentationEngine.SubjectToolsAvailable.copy(autoSubjects = Capability.NeedsDownload(bytes = null))
            engine.prepareStatuses = flowOf(ModelDownloadStatus.ServerUnavailable)
            val viewModel = viewModel()
            advanceUntilIdle()
            assertIs<StickerMakerState.Failed>(viewModel.state.value)

            engine.prepareStatuses = flowOf(ModelDownloadStatus.Completed)
            viewModel.retry()
            advanceUntilIdle()

            assertIs<StickerMakerState.Styling>(viewModel.state.value)
            assertEquals(listOf(PHOTO), engine.openedUris)
            assertFalse(session.closed)
        }

    @Test
    fun `a download this device cannot make offers no retry`() =
        runTest(dispatcher) {
            engine.mutableCapabilities.value =
                FakeStickerSegmentationEngine.SubjectToolsAvailable.copy(autoSubjects = Capability.NeedsDownload(bytes = null))
            engine.prepareStatuses = flowOf(ModelDownloadStatus.NotSupported)
            val viewModel = viewModel()
            advanceUntilIdle()

            val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)
            assertEquals(StickerMakerError.ModelInstallFailed(ModelDownloadStatus.NotSupported), failed.error)
            assertFalse(failed.canRetry)
        }

    @Test
    fun `Play services found missing while preparing is named instead of the download`() =
        runTest(dispatcher) {
            val playServicesMissing = Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING)
            engine.mutableCapabilities.value =
                FakeStickerSegmentationEngine.SubjectToolsAvailable.copy(autoSubjects = Capability.Preparing(ModelDownloadStatus.Idle))
            engine.prepareStatuses =
                flow {
                    engine.mutableCapabilities.value =
                        FakeStickerSegmentationEngine.SubjectToolsAvailable.copy(
                            autoSubjects = playServicesMissing,
                            pickSubject = playServicesMissing,
                        )
                    emit(ModelDownloadStatus.NotSupported)
                }
            val viewModel = viewModel()
            advanceUntilIdle()

            val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)
            assertEquals(StickerMakerError.AutoSubjectsUnavailable(UnavailableReason.PLAY_SERVICES_MISSING), failed.error)
            assertFalse(failed.canRetry)
        }
}
