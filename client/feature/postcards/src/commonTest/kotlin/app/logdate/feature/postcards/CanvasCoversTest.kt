package app.logdate.feature.postcards

import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.feature.postcards.fakes.FakePostcardRepository
import app.logdate.feature.postcards.fakes.FakeStickerRepository
import app.logdate.feature.postcards.memories.CanvasCover
import app.logdate.feature.postcards.memories.CanvasCovers
import app.logdate.feature.postcards.memories.FinishedCanvases
import app.logdate.feature.postcards.memories.toPostcard
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.ElementTransform
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.ui.withRatio
import app.logdate.shared.model.PhotoPresentation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

class CanvasCoversTest {
    private val document = PostcardDocument(id = Uuid.random(), title = "", createdAt = START, modifiedAt = START)
    private val photo =
        CanvasElement.Photo(
            id = Uuid.random(),
            momentRef = Uuid.random(),
            mediaUri = "photo",
            width = 300f,
            height = 200f,
            presentation = PhotoPresentation.EdgeToEdge,
        )

    @Test
    fun `nothing is listed while postcards are turned off`() =
        runTest {
            assertEquals(emptyList(), covers(isOn = false).observeAll().first())
            assertEquals(listOf(document.id), covers(isOn = true).observeAll().first().map { it.id })
        }

    @Test
    fun `a slide with a size has that shape`() {
        val carousel = document.copy(frame = CanvasFrame.carousel(CanvasSize.STORY, slideCount = 3), elements = listOf(photo))

        val cover = CanvasCover(carousel, emptyMap())
        assertEquals(9f / 16, cover.shape, 0.001f)
        assertTrue(cover.isCarousel)
        assertEquals(listOf(photo.momentRef), cover.photoRefs)
    }

    @Test
    fun `a free postcard is shaped like what is on it`() {
        val beside = photo.copy(id = Uuid.random(), transform = ElementTransform(x = 300f))

        val one = CanvasCover(document.copy(elements = listOf(photo)), emptyMap())
        val two = CanvasCover(document.copy(elements = listOf(photo, beside)), emptyMap())
        assertTrue(one.shape in 1.2f..1.6f, "shape was ${one.shape}")
        assertTrue(two.shape > one.shape * 1.5f, "shape was ${two.shape}")
    }

    @Test
    fun `an empty postcard still has a shape`() {
        assertTrue(CanvasCover(document, emptyMap()).shape in CanvasSize.MIN_RATIO..CanvasSize.MAX_RATIO)
    }

    @Test
    fun `an edited cover is drawn again and the same one is not`() {
        assertEquals(CanvasCover(document, emptyMap()), CanvasCover(document, mapOf(Uuid.random() to "unused")))
        assertNotEquals(CanvasCover(document, emptyMap()), CanvasCover(document.copy(modifiedAt = START + 1.minutes), emptyMap()))
    }

    @Test
    fun `a cover fills a tile of another shape by cropping or by showing more`() {
        val square = CanvasArea(0f, 0f, 100f, 100f)

        assertEquals(CanvasArea(0f, 25f, 100f, 75f), square.withRatio(2f, crop = true))
        assertEquals(CanvasArea(25f, 0f, 75f, 100f), square.withRatio(0.5f, crop = true))
        assertEquals(CanvasArea(-50f, 0f, 150f, 100f), square.withRatio(2f, crop = false))
        assertEquals(CanvasArea(0f, -50f, 100f, 150f), square.withRatio(0.5f, crop = false))
    }

    private fun covers(isOn: Boolean) =
        CanvasCovers(
            FinishedCanvases(FakePostcardRepository(listOf(document.toPostcard { "Untitled" }))),
            FakeStickerRepository(),
            object : FeatureFlagStore {
                override fun observe(flag: FeatureFlag): Flow<Boolean> = flowOf(isOn)

                override suspend fun setEnabled(
                    flag: FeatureFlag,
                    enabled: Boolean,
                ) = Unit
            },
        )

    private companion object {
        val START = Instant.parse("2026-12-20T12:00:00Z")
    }
}
