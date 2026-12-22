package app.logdate.feature.stickers.maker

import app.logdate.feature.stickers.maker.launch.PickedPhoto
import app.logdate.feature.stickers.segmentation.FakeSegmentationSession
import app.logdate.feature.stickers.segmentation.FakeStickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.OpenResult
import app.logdate.feature.stickers.segmentation.fakeSubject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlin.test.assertTrue

private const val COPIED_PHOTO = "file:///media/picked.jpg"

/**
 * A photo the system picker hands over is copied by the view model, so the copy outlives the screen
 * that launched the picker, as it must across an Android rotation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StickerMakerPhotoImportTest {
    private val dispatcher = StandardTestDispatcher()
    private val engine = FakeStickerSegmentationEngine()
    private val session = FakeSegmentationSession(width = 8, height = 8)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        engine.openHandler = { OpenResult.Opened(session) }
        session.cutoutHandler = { mask, _ -> Result.success(fixedCutout(mask)) }
        session.subjectsResult = Result.success(listOf(fakeSubject(id = 1, width = 8, height = 8) { x, y -> x in 2..5 && y in 2..5 }))
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() =
        StickerMakerViewModel(
            sourceUri = null,
            sourceNoteId = null,
            engine = engine,
            saver = StickerSaver(RecordingMediaManager(), FakeStickerRepository(), FakeNotesRepository(), dispatcher),
            computeDispatcher = dispatcher,
        )

    @Test
    fun `a chosen photo shows its copy in progress and then opens the copy`() =
        runTest(dispatcher) {
            val copied = CompletableDeferred<String?>()
            val viewModel = viewModel()

            viewModel.importPhoto { copied.await() }
            advanceUntilIdle()

            assertEquals(StickerMakerState.Preparing(PreparingStep.AddingPhoto), viewModel.state.value)
            assertTrue(engine.openedUris.isEmpty())

            copied.complete(COPIED_PHOTO)
            advanceUntilIdle()

            assertEquals(listOf(COPIED_PHOTO), engine.openedUris)
            assertIs<StickerMakerState.Styling>(viewModel.state.value)
        }

    @Test
    fun `a chosen photo that could not be copied says so`() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            viewModel.importPhoto(PickedPhoto { null })
            advanceUntilIdle()

            val failed = assertIs<StickerMakerState.Failed>(viewModel.state.value)
            assertEquals(StickerMakerError.PhotoNotImported, failed.error)
            assertFalse(failed.canRetry)
            assertTrue(engine.openedUris.isEmpty())
        }

    @Test
    fun `a copy that throws is reported as a photo that could not be added`() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            viewModel.importPhoto { error("The picker's grant expired") }
            advanceUntilIdle()

            assertEquals(StickerMakerError.PhotoNotImported, assertIs<StickerMakerState.Failed>(viewModel.state.value).error)
        }
}
