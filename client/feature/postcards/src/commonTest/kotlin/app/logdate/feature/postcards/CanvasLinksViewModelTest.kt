package app.logdate.feature.postcards

import app.logdate.client.repository.postcards.Postcard
import app.logdate.feature.postcards.fakes.FakeCanvasMemories
import app.logdate.feature.postcards.fakes.FakePostcardRepository
import app.logdate.feature.postcards.fakes.FakeStickerRepository
import app.logdate.feature.postcards.memories.FinishedCanvases
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.ui.DayCanvasesViewModel
import app.logdate.feature.postcards.ui.PostcardViewerUiState
import app.logdate.feature.postcards.ui.PostcardViewerViewModel
import app.logdate.feature.postcards.ui.PostcardsCollectionViewModel
import app.logdate.feature.postcards.ui.YearCarousel
import app.logdate.feature.postcards.ui.YearCarouselViewModel
import app.logdate.feature.postcards.ui.yearToLookBackOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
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

/** Finished carousels show up on their day and year, and can be deleted. */
@OptIn(ExperimentalCoroutinesApi::class)
class CanvasLinksViewModelTest {
    private val day = LocalDate(2026, 6, 14)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a day shows the canvases made from it and no others`() =
        runTest {
            val fromDay = canvas(day = day)
            val newer = Postcard(Uuid.random(), "", time, time, documentJson = """{"version":99}""")
            val postcards =
                FakePostcardRepository(
                    listOf(fromDay.stored(), canvas(day = LocalDate(2026, 6, 15)).stored(), canvas(year = 2026).stored(), newer),
                )
            val viewModel = DayCanvasesViewModel(day, FinishedCanvases(postcards), FakeStickerRepository())
            follow(viewModel.shelf)

            assertEquals(listOf(fromDay), viewModel.shelf.value.canvases)
        }

    @Test
    fun `the collection has everything made so far`() =
        runTest {
            val made = listOf(canvas(day = day), canvas(year = 2026), canvas())
            val viewModel =
                PostcardsCollectionViewModel(FinishedCanvases(FakePostcardRepository(made.map { it.stored() })), FakeStickerRepository())
            assertNull(viewModel.shelf.value)
            follow(viewModel.shelf)

            assertEquals(made, viewModel.shelf.value?.canvases)
        }

    @Test
    fun `a year offers a carousel until one is made and again after it is deleted`() =
        runTest {
            val postcards = FakePostcardRepository()
            val viewModel = yearViewModel(postcards, months = 5)
            follow(viewModel.carousel)
            assertEquals(5, assertIs<YearCarousel.Offer>(viewModel.carousel.value).photos.size)

            val made = canvas(year = 2026)
            postcards.createPostcard(made.stored())
            advanceUntilIdle()
            assertEquals(made, assertIs<YearCarousel.Made>(viewModel.carousel.value).document)

            postcards.deletePostcard(made.id)
            advanceUntilIdle()
            assertIs<YearCarousel.Offer>(viewModel.carousel.value)
        }

    @Test
    fun `a year with photos from two months offers nothing`() =
        runTest {
            val viewModel = yearViewModel(FakePostcardRepository(), months = 2)
            follow(viewModel.carousel)

            assertEquals(YearCarousel.None, viewModel.carousel.value)
        }

    @Test
    fun `the year is offered in December and January only`() {
        assertEquals(2026, yearToLookBackOn(LocalDate(2026, 12, 1)))
        assertEquals(2026, yearToLookBackOn(LocalDate(2027, 1, 31)))
        assertNull(yearToLookBackOn(LocalDate(2027, 2, 1)))
        assertNull(yearToLookBackOn(LocalDate(2026, 11, 30)))
    }

    @Test
    fun `deleting keeps the canvas on screen until the viewer closes`() =
        runTest {
            val document = canvas(day = day)
            val postcards = FakePostcardRepository(listOf(document.stored()))
            val viewModel = PostcardViewerViewModel(document.id, postcards, FakeStickerRepository())
            follow(viewModel.uiState)
            assertFalse(viewModel.isDeleted.value)

            viewModel.delete()
            advanceUntilIdle()

            assertTrue(viewModel.isDeleted.value)
            assertNull(postcards.getPostcard(document.id))
            assertEquals(document, assertIs<PostcardViewerUiState.Loaded>(viewModel.uiState.value).document)
        }

    @Test
    fun `a canvas that does not exist is unavailable`() =
        runTest {
            val viewModel = PostcardViewerViewModel(Uuid.random(), FakePostcardRepository(), FakeStickerRepository())
            follow(viewModel.uiState)

            assertEquals(PostcardViewerUiState.Unavailable, viewModel.uiState.value)
        }

    private fun yearViewModel(
        postcards: FakePostcardRepository,
        months: Int,
    ): YearCarouselViewModel {
        val photos = List(months) { it + 1 to MemoryPhoto("file:///$it.jpg", Uuid.random(), time) }
        return YearCarouselViewModel(2026, FinishedCanvases(postcards), FakeStickerRepository(), FakeCanvasMemories(months = photos))
    }

    private fun TestScope.follow(flow: Flow<*>) {
        backgroundScope.launch { flow.collect { } }
        advanceUntilIdle()
    }

    private val time = Instant.parse("2026-06-14T12:00:00Z")

    private fun canvas(
        day: LocalDate? = null,
        year: Int? = null,
    ) = PostcardDocument(id = Uuid.random(), title = "", createdAt = time, modifiedAt = time, day = day, year = year)

    private fun PostcardDocument.stored() =
        Postcard(id, title, createdAt, modifiedAt, documentJson = PostcardDocument.json.encodeToString(PostcardDocument.serializer(), this))
}
