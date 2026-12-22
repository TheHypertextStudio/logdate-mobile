@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import app.logdate.client.repository.postcards.Postcard
import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.client.repository.stickers.NewSticker
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.postcards.memories.CanvasMemories
import app.logdate.feature.postcards.memories.DayMaterial
import app.logdate.feature.postcards.memories.FinishedCanvases
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.ui.DayCanvases
import app.logdate.feature.postcards.ui.DayCanvasesViewModel
import app.logdate.feature.postcards.ui.YearCarouselCard
import app.logdate.feature.postcards.ui.YearCarouselViewModel
import app.logdate.feature.rewind.ui.RewindScreenContent
import app.logdate.feature.rewind.ui.overview.RewindOverviewPeriod
import app.logdate.feature.rewind.ui.overview.RewindOverviewScreenUiState
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import app.logdate.feature.rewind.ui.overview.RewindSceneMemory
import app.logdate.feature.timeline.ui.details.TimelineDayDetailPanel
import app.logdate.shared.model.PhotoPresentation
import app.logdate.shared.model.stickers.Sticker
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.theme.Spacing
import app.logdate.ui.timeline.ImageNoteUiState
import app.logdate.ui.timeline.TimelineDayUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.LocalDate
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Rewind and a day lead to the canvas editor, and to what was already made with it. */
@OptIn(ExperimentalTestApi::class)
class CanvasWaysInTest {
    @Test
    fun rewindMakesACarouselOfTheYear() =
        scene {
            var made = 0
            show { Rewind(year(emptyList()), onMake = { made++ }) }
            save("rewind-year-offer")

            onNodeWithText("Your 2026").performClick()

            assertEquals(1, made)
        }

    @Test
    fun rewindOpensTheCarouselAlreadyMade() =
        scene {
            val canvas = canvas(year = 2026)
            var opened: Uuid? = null
            show { Rewind(year(listOf(canvas)), onOpen = { opened = it }) }
            save("rewind-year-made")

            onNodeWithText("12 slides").performClick()

            assertEquals(canvas.id, opened)
        }

    @Test
    fun rewindBesideTheRail() =
        scene(width = 1100, height = 800) {
            show { Rewind(year(emptyList())) }
            save("rewind-year-tablet")
        }

    @Test
    fun rewindWithLargeText() =
        scene(fontScale = 2f) {
            show(isDark = true) { Rewind(year(emptyList())) }
            save("rewind-year-large-text")
        }

    @Test
    fun dayMakesACarouselAndOpensOnesMadeFromIt() =
        scene {
            val canvas = canvas(day = day)
            var made = 0
            var opened: Uuid? = null
            val finished = DayCanvasesViewModel(day, FinishedCanvases(StoredPostcards(listOf(canvas))), NoStickers)
            show {
                TimelineDayDetailPanel(
                    uiState =
                        TimelineDayUiState(
                            summary = "A walk around Mirror Lake with Milo, then coffee on the way home.",
                            date = day,
                            notes = photos.take(1).map { ImageNoteUiState(it.momentRef, it.mediaUri, noon) },
                        ),
                    onExit = {},
                    onMakeCarousel = { made++ },
                    madeFromDay = { DayCanvases(day, onOpen = { opened = it }, viewModel = finished) },
                )
            }
            save("day")

            onNodeWithContentDescription("Make a carousel").performClick()
            onNodeWithContentDescription("Carousel").performClick()

            assertEquals(1, made)
            assertEquals(canvas.id, opened)
        }

    @Composable
    private fun Rewind(
        viewModel: YearCarouselViewModel,
        onMake: () -> Unit = {},
        onOpen: (Uuid) -> Unit = {},
    ) = RewindScreenContent(
        state = RewindOverviewScreenUiState.Ready(pastRewinds = emptyList(), mostRecentRewind = week),
        onOpenRewind = {},
        selectedPeriod = RewindOverviewPeriod.ThisWeek,
        onSelectPeriod = {},
        onRefreshCurrentWeek = {},
        aboveWeeks = {
            YearCarouselCard(2026, onMake, onOpen, Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm), viewModel)
        },
    )

    private class Scene(
        val test: DesktopComposeUiTest,
        private val fontScale: Float,
    ) {
        fun show(
            isDark: Boolean = false,
            content: @Composable () -> Unit,
        ) {
            test.setContent {
                CompositionLocalProvider(LocalDensity provides Density(SCALE.toFloat(), fontScale)) {
                    LogDateTheme(dynamicColor = false, darkTheme = isDark, content = content)
                }
            }
            test.waitForIdle()
            // Pictures load on other threads, which the test clock doesn't wait for.
            Thread.sleep(900)
            test.waitForIdle()
        }

        fun save(name: String) {
            val output = File("build/reports/canvas-ways-in/$name.png")
            output.parentFile.mkdirs()
            val image = Image.makeFromBitmap(test.onRoot().captureToImage().asSkiaBitmap())
            output.writeBytes(checkNotNull(image.encodeToData()).bytes)
        }

        fun onNodeWithText(text: String) = test.onNodeWithText(text)

        fun onNodeWithContentDescription(name: String) = test.onNodeWithContentDescription(name)
    }

    private fun scene(
        width: Int = 400,
        height: Int = 860,
        fontScale: Float = 1f,
        block: Scene.() -> Unit,
    ) = runDesktopComposeUiTest(width = width * SCALE, height = height * SCALE) { Scene(this, fontScale).block() }

    private class StoredPostcards(
        canvases: List<PostcardDocument>,
    ) : PostcardRepository {
        private val stored =
            canvases.map {
                Postcard(
                    it.id,
                    it.title,
                    it.createdAt,
                    it.modifiedAt,
                    documentJson = PostcardDocument.json.encodeToString(PostcardDocument.serializer(), it),
                )
            }

        override fun observeAllPostcards(): Flow<List<Postcard>> = flowOf(stored)

        override fun observePostcard(id: Uuid): Flow<Postcard?> = flowOf(stored.find { it.id == id })

        override suspend fun getPostcard(id: Uuid): Postcard? = stored.find { it.id == id }

        override suspend fun createPostcard(postcard: Postcard) = Unit

        override suspend fun updatePostcard(postcard: Postcard) = Unit

        override suspend fun deletePostcard(id: Uuid) = Unit
    }

    private object NoStickers : StickerRepository {
        override fun observeStickers(): Flow<List<Sticker>> = flowOf(emptyList())

        override suspend fun createSticker(sticker: NewSticker): Sticker = error("No stickers are made here")

        override suspend fun discardUnsavedFiles(uris: Collection<String>) = Unit

        override suspend fun replaceSourceMedia(
            id: Uuid,
            mediaRef: String,
        ): Sticker? = null
    }

    private object YearMemories : CanvasMemories {
        override fun observeDay(day: LocalDate): Flow<DayMaterial> = flowOf(DayMaterial(day))

        override fun observeAllPhotos(): Flow<List<MemoryPhoto>> = flowOf(photos)

        override suspend fun photos(mediaIds: List<Uuid>): List<MemoryPhoto> = photos

        override suspend fun photoOfEachMonth(year: Int): List<Pair<Int, MemoryPhoto>> =
            photos.mapIndexed { index, photo ->
                index + 1 to photo
            }

        override suspend fun withShapes(photos: List<MemoryPhoto>): List<MemoryPhoto> = photos
    }

    private companion object {
        const val SCALE = 2
        val day = LocalDate(2026, 6, 14)
        val noon = Instant.parse("2026-06-14T12:00:00Z")
        val samplePhoto: String = File("../android-main/src/debug/res/drawable/workspace_sample_photo.jpg").toURI().toString()

        val photos: List<MemoryPhoto> =
            (
                System
                    .getenv(
                        "LOGDATE_SCENE_PHOTOS",
                    )?.let {
                        File(it)
                            .listFiles()
                            .orEmpty()
                            .sorted()
                            .map { file -> file.toURI().toString() }
                    }
                    ?: List(12) { samplePhoto }
            ).take(12)
                .map { MemoryPhoto(it, Uuid.random(), noon) }

        val week =
            RewindPreviewUiState(
                rewindId = Uuid.random(),
                label = "This week so far",
                title = "A little room to breathe",
                message = "A quiet walk and a slower morning.",
                start = LocalDate(2026, 12, 21),
                end = LocalDate(2026, 12, 27),
                rewindAvailable = true,
                entryCount = 3,
                photoCount = 1,
                memories = listOf(RewindSceneMemory.Visual(photos.last().mediaUri), RewindSceneMemory.Writing("I took the long way home.")),
                heroImageUri = photos.last().mediaUri,
            )

        fun year(made: List<PostcardDocument>) =
            YearCarouselViewModel(2026, FinishedCanvases(StoredPostcards(made)), NoStickers, YearMemories)

        fun canvas(
            day: LocalDate? = null,
            year: Int? = null,
        ): PostcardDocument {
            val frame = CanvasFrame(format = CanvasFormat.CAROUSEL, size = CanvasSize.PORTRAIT, slideCount = 12)
            return PostcardDocument(
                id = Uuid.random(),
                title = "",
                createdAt = noon,
                modifiedAt = noon,
                day = day,
                year = year,
                frame = frame,
                elements =
                    listOf(
                        CanvasElement.Photo(
                            id = Uuid.random(),
                            momentRef = photos.first().momentRef,
                            mediaUri = photos.first().mediaUri,
                            width = frame.width,
                            height = frame.height,
                            presentation = PhotoPresentation.EdgeToEdge,
                        ),
                    ),
            )
        }
    }
}
