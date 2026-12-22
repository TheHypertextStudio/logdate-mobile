package app.logdate.feature.stickers.maker

import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.feature.stickers.segmentation.Capability
import app.logdate.feature.stickers.segmentation.FakeSegmentationSession
import app.logdate.feature.stickers.segmentation.FakeStickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.OpenResult
import app.logdate.feature.stickers.segmentation.SegmentationError
import app.logdate.feature.stickers.segmentation.SegmentationException
import app.logdate.feature.stickers.segmentation.UnavailableReason
import app.logdate.feature.stickers.segmentation.fakeSubject
import app.logdate.shared.model.stickers.StickerPlace
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val PHOTO = "file:///photos/lake.jpg"
private const val OTHER_PHOTO = "file:///photos/dog.jpg"
private val CAPTURED_AT = Instant.parse("2026-09-30T18:45:00Z")

@OptIn(ExperimentalCoroutinesApi::class)
class StickerMakerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val engine = FakeStickerSegmentationEngine()
    private val session = FakeSegmentationSession(width = 8, height = 8)
    private val media = RecordingMediaManager()
    private val stickers = FakeStickerRepository()
    private val notes = FakeNotesRepository()
    private val leftSubject = fakeSubject(id = 1, width = 8, height = 8) { x, y -> x in 0..3 && y in 2..5 }
    private val rightSubject = fakeSubject(id = 2, width = 8, height = 8) { x, y -> x in 4..7 && y in 2..5 }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        engine.openHandler = { OpenResult.Opened(session) }
        session.cutoutHandler = { mask, _ -> Result.success(fixedCutout(mask)) }
        session.subjectsResult = Result.success(listOf(leftSubject, rightSubject))
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        sourceUri: String? = PHOTO,
        sourceNoteId: Uuid? = null,
    ) = StickerMakerViewModel(
        sourceUri = sourceUri,
        sourceNoteId = sourceNoteId,
        engine = engine,
        saver = StickerSaver(media, stickers, notes, dispatcher),
        computeDispatcher = dispatcher,
    )

    /** Runs an opened photo up to and including its cut-out, whatever that produced. */
    private fun TestScope.cutOut(viewModel: StickerMakerViewModel) {
        advanceUntilIdle()
    }

    private fun TestScope.reachStyling(viewModel: StickerMakerViewModel): StickerMakerState.Styling {
        cutOut(viewModel)
        return assertIs<StickerMakerState.Styling>(viewModel.state.value)
    }

    /** Gives every photo opened from now on its own session, like the real engines; starting over closes the last one. */
    private fun openEachPhotoInItsOwnSession() {
        engine.openHandler = {
            OpenResult.Opened(
                FakeSegmentationSession(width = 8, height = 8).apply {
                    cutoutHandler = session.cutoutHandler
                    subjectsResult = session.subjectsResult
                },
            )
        }
    }

    @Test
    fun `detected subjects open straight into the default look`() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            val styling = reachStyling(viewModel)

            assertEquals(StickerStyle.Default, styling.style)
            assertEquals(8, styling.bitmap.width)
            assertTrue(styling.outline.points.isNotEmpty(), "the die-cut outline is ready before the preview shows")
            val cut = session.cutoutRequests.single().mask
            assertTrue(cut[1, 3] >= 128 && cut[6, 3] >= 128, "both subjects are cut out together")
            assertEquals(listOf(PHOTO), engine.openedUris)
        }

    @Test
    fun `saving stores the sticker with the moment it came from`() =
        runTest(dispatcher) {
            val noteId = Uuid.random()
            val place = NotePlace(id = Uuid.random(), name = "Lake Merritt", latitude = 37.80, longitude = -122.26)
            notes.create(
                JournalNote.Image(
                    uid = noteId,
                    creationTimestamp = CAPTURED_AT,
                    lastUpdated = CAPTURED_AT,
                    mediaRef = PHOTO,
                    location = NoteLocation(place = place),
                ),
            )
            val viewModel = viewModel(sourceNoteId = noteId)
            reachStyling(viewModel)

            viewModel.save()
            advanceUntilIdle()

            val saved = assertIs<StickerMakerState.Saved>(viewModel.state.value)
            val sticker = stickers.stickers.value.single()
            assertEquals(sticker.id, saved.stickerId)
            assertEquals(
                StickerSource.Cutout(mediaRef = PHOTO, noteId = noteId, engine = FakeStickerSegmentationEngine.ENGINE_ID),
                sticker.source,
            )
            assertEquals(CAPTURED_AT, sticker.sourceCapturedAt)
            assertEquals(StickerPlace(id = place.id, name = "Lake Merritt"), sticker.sourcePlace)
            assertEquals(StickerStyle.Default, sticker.style)
        }

    @Test
    fun `a photo that cannot be opened says so and offers no retry`() =
        runTest(dispatcher) {
            engine.openHandler = { OpenResult.Failed(SegmentationError.DecodeFailed) }
            val viewModel = viewModel()
            advanceUntilIdle()

            val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)
            assertEquals(StickerMakerError.PhotoUnreadable, failed.error)
            assertFalse(failed.canRetry)
        }

    @Test
    fun `each segmentation failure is reported as itself`() =
        runTest(dispatcher) {
            val cases =
                listOf(
                    Triple(SegmentationError.ModelNotReady, StickerMakerError.ModelNotReady, true),
                    Triple(SegmentationError.PlayServicesMissing, StickerMakerError.PlayServicesMissing, false),
                    Triple(SegmentationError.Unexpected("model crashed"), StickerMakerError.SegmentationFailed("model crashed"), true),
                )
            for ((error, expected, retryable) in cases) {
                session.subjectsResult = Result.failure(SegmentationException(error))
                val viewModel = viewModel()
                advanceUntilIdle()

                val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)
                assertEquals(expected, failed.error)
                assertEquals(retryable, failed.canRetry, "retry for $error")
            }
        }

    @Test
    fun `a model download shows its progress before subjects are found`() =
        runTest(dispatcher) {
            engine.mutableCapabilities.value =
                FakeStickerSegmentationEngine.SubjectToolsAvailable.copy(autoSubjects = Capability.NeedsDownload(bytes = 100))
            engine.prepareStatuses =
                flowOf(
                    ModelDownloadStatus.Downloading(bytesDownloaded = 25, totalBytes = 100),
                    ModelDownloadStatus.Downloading(bytesDownloaded = 75, totalBytes = 100),
                    ModelDownloadStatus.Completed,
                )
            val states = mutableListOf<StickerMakerState>()
            val viewModel = viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.toList(states) }

            advanceUntilIdle()

            val steps = states.filterIsInstance<StickerMakerState.Preparing>().map { it.step }
            assertEquals(
                listOf(
                    PreparingStep.OpeningPhoto,
                    PreparingStep.DownloadingModel(0.25f),
                    PreparingStep.DownloadingModel(0.75f),
                    PreparingStep.FindingSubjects,
                ),
                steps.take(4),
            )
        }

    @Test
    fun `Android checks for its model before finding subjects`() =
        runTest(dispatcher) {
            engine.mutableCapabilities.value =
                FakeStickerSegmentationEngine.SubjectToolsAvailable.copy(autoSubjects = Capability.Preparing(ModelDownloadStatus.Idle))
            val viewModel = viewModel()

            reachStyling(viewModel)

            assertEquals(1, engine.prepareCollections)
        }

    @Test
    fun `a failed model download names what went wrong`() =
        runTest(dispatcher) {
            engine.mutableCapabilities.value =
                FakeStickerSegmentationEngine.SubjectToolsAvailable.copy(autoSubjects = Capability.NeedsDownload(bytes = null))
            engine.prepareStatuses = flowOf(ModelDownloadStatus.NoNetwork)
            val viewModel = viewModel()
            advanceUntilIdle()

            val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)
            assertEquals(StickerMakerError.ModelInstallFailed(ModelDownloadStatus.NoNetwork), failed.error)
            assertTrue(failed.canRetry)
        }

    @Test
    fun `trying again after a failed model download collects it again and reaches styling`() =
        runTest(dispatcher) {
            engine.mutableCapabilities.value =
                FakeStickerSegmentationEngine.SubjectToolsAvailable.copy(autoSubjects = Capability.NeedsDownload(bytes = null))
            engine.prepareStatuses = flowOf(ModelDownloadStatus.NoNetwork)
            val viewModel = viewModel()
            advanceUntilIdle()
            val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)
            assertEquals(StickerMakerError.ModelInstallFailed(ModelDownloadStatus.NoNetwork), failed.error)
            assertTrue(failed.canRetry)
            assertEquals(Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED), engine.capabilities.value.autoSubjects)
            assertEquals(1, engine.prepareCollections)

            engine.prepareStatuses = flowOf(ModelDownloadStatus.Completed)
            viewModel.retry()

            reachStyling(viewModel)
            assertEquals(2, engine.prepareCollections)
        }

    // Replaced in Task 7: an empty result opens the lasso instead.
    @Test
    fun `a photo with nothing detected says so rather than failing to load`() =
        runTest(dispatcher) {
            session.subjectsResult = Result.success(emptyList())
            val viewModel = viewModel()
            advanceUntilIdle()

            assertEquals(StickerMakerError.NothingDetected, assertIs<StickerMakerState.Failed>(viewModel.state.value).error)
        }

    // Replaced in Task 7: unavailable automatic cut-outs open the lasso instead.
    @Test
    fun `unavailable automatic cut-outs name the reason`() =
        runTest(dispatcher) {
            engine.mutableCapabilities.value =
                FakeStickerSegmentationEngine.SubjectToolsAvailable.copy(
                    autoSubjects = Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING),
                )
            val viewModel = viewModel()
            advanceUntilIdle()

            assertEquals(
                StickerMakerError.AutoSubjectsUnavailable(UnavailableReason.PLAY_SERVICES_MISSING),
                assertIs<StickerMakerState.Failed>(viewModel.state.value).error,
            )
        }

    @Test
    fun `a failed save can be retried without cutting out again`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            reachStyling(viewModel)
            stickers.failNextCreate = true

            viewModel.save()
            advanceUntilIdle()
            val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)
            assertEquals(StickerMakerError.SaveFailed, failed.error)
            assertTrue(failed.canRetry)

            viewModel.retry()
            advanceUntilIdle()

            assertIs<StickerMakerState.Saved>(viewModel.state.value)
            assertEquals(1, session.cutoutRequests.size)
        }

    @Test
    fun `a cut-out that cannot be rendered can be retried`() =
        runTest(dispatcher) {
            session.cutoutHandler = { _, _ ->
                Result.failure(SegmentationException(SegmentationError.Unexpected("could not encode the sticker artwork")))
            }
            val viewModel = viewModel()
            cutOut(viewModel)
            val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)
            assertEquals(StickerMakerError.CutoutFailed, failed.error)
            assertTrue(failed.canRetry)

            session.cutoutHandler = { mask, _ -> Result.success(fixedCutout(mask)) }
            viewModel.retry()
            advanceUntilIdle()

            assertIs<StickerMakerState.Styling>(viewModel.state.value)
        }

    @Test
    fun `a mask that selects nothing is reported without a retry that could not help`() =
        runTest(dispatcher) {
            session.cutoutHandler = { _, _ -> Result.success(null) }
            val viewModel = viewModel()
            cutOut(viewModel)

            val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)

            assertEquals(StickerMakerError.NothingSelected, failed.error)
            assertFalse(failed.canRetry)
        }

    @Test
    fun `a cut-out failure that retrying cannot fix names its cause`() =
        runTest(dispatcher) {
            session.cutoutHandler = { _, _ -> Result.failure(SegmentationException(SegmentationError.DecodeFailed)) }
            val viewModel = viewModel()
            cutOut(viewModel)

            val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)

            assertEquals(StickerMakerError.PhotoUnreadable, failed.error)
            assertFalse(failed.canRetry)
        }

    @Test
    fun `without a photo the maker waits at the start`() =
        runTest(dispatcher) {
            val viewModel = viewModel(sourceUri = null)
            advanceUntilIdle()
            assertEquals(StickerMakerState.Start, viewModel.state.value)
            assertTrue(engine.openedUris.isEmpty())

            viewModel.open(OTHER_PHOTO)
            reachStyling(viewModel)

            assertEquals(listOf(OTHER_PHOTO), engine.openedUris)
        }

    @Test
    fun `starting over closes the open photo`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            reachStyling(viewModel)

            viewModel.chooseAnotherPhoto()

            assertEquals(StickerMakerState.Start, viewModel.state.value)
            assertTrue(session.closed)
        }

    @Test
    fun `a different photo is not credited to the original note`() =
        runTest(dispatcher) {
            val noteId = Uuid.random()
            notes.create(JournalNote.Image(uid = noteId, creationTimestamp = CAPTURED_AT, lastUpdated = CAPTURED_AT, mediaRef = PHOTO))
            val viewModel = viewModel(sourceNoteId = noteId)
            reachStyling(viewModel)
            viewModel.chooseAnotherPhoto()
            openEachPhotoInItsOwnSession()
            viewModel.open(OTHER_PHOTO)
            reachStyling(viewModel)

            viewModel.save()
            advanceUntilIdle()

            val sticker = stickers.stickers.value.single()
            assertEquals(StickerSource.Cutout(mediaRef = OTHER_PHOTO, noteId = null, engine = "fake"), sticker.source)
            assertNull(sticker.sourceCapturedAt)
        }

    @Test
    fun `a photo that could not be copied says so`() =
        runTest(dispatcher) {
            val viewModel = viewModel(sourceUri = null)

            viewModel.onPhotoUnavailable(StickerMakerError.PhotoNotImported)

            val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)
            assertEquals(StickerMakerError.PhotoNotImported, failed.error)
            assertFalse(failed.canRetry)
        }
}
