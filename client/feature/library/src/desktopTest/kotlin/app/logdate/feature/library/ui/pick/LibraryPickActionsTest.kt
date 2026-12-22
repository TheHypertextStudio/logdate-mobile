package app.logdate.feature.library.ui.pick

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.feature.library.ui.LibraryScreenContent
import app.logdate.feature.library.ui.LibraryUiState
import app.logdate.ui.common.MultiSelectState
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.YearMonth
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** What the Library offers for picked items once postcards and carousels are on. */
@OptIn(ExperimentalTestApi::class)
class LibraryPickActionsTest {
    private val note = Uuid.random()
    private val photos =
        pictures.mapIndexed { index, picture ->
            item(
                picture.toURI().toString() + "#$index",
                noteIds =
                    if (index ==
                        0
                    ) {
                        listOf(note)
                    } else {
                        emptyList()
                    },
            )
        }
    private val video = item("file:///video.mp4", isVideo = true)
    private val page = item("", noteIds = listOf(Uuid.random())).copy(isHandwriting = true)
    private val carousels = mutableListOf<List<Uuid>>()

    @Test
    fun `a carousel starts from the picked photos in order`() =
        library(listOf(photos[2], photos[0])) {
            onNodeWithText("Postcard").assertIsDisplayed()
            onNodeWithText("Carousel").performClick()
            assertEquals(listOf(listOf(photos[2].uid, note)), carousels)
        }

    @Test
    fun `videos alone can't be made into a carousel`() =
        library(listOf(video)) {
            onNodeWithText("Share").assertIsDisplayed()
            onNodeWithText("Postcard").assertDoesNotExist()
            onNodeWithText("Carousel").assertDoesNotExist()
        }

    @Test
    fun `handwriting can be put in a journal but has no file to share`() =
        library(listOf(page)) {
            onNodeWithText("Add to journal").assertIsDisplayed()
            listOf("Share", "Write", "Postcard", "Carousel").forEach { onNodeWithText(it).assertDoesNotExist() }
        }

    @Test
    fun `every action fits on a phone`() = library(photos.take(3), name = "phone") { assertActionsShown() }

    @Test
    fun `every action fits on a small phone with large text`() =
        library(photos.take(3), width = 360, height = 740, fontScale = 2f, name = "large-text") { assertActionsShown() }

    @Test
    fun `every action fits on a tablet`() = library(photos.take(3), width = 1280, height = 800, name = "tablet") { assertActionsShown() }

    private fun ComposeUiTest.assertActionsShown() =
        listOf("Share", "Write", "Add to journal", "Postcard", "Carousel").forEach { onNodeWithText(it).assertIsDisplayed() }

    private fun library(
        picked: List<LibraryMediaItem>,
        width: Int = 411,
        height: Int = 860,
        fontScale: Float = 1f,
        name: String? = null,
        test: ComposeUiTest.() -> Unit,
    ) = runDesktopComposeUiTest(width = width * SCALE, height = height * SCALE) {
        val picks = MultiSelectState()
        picked.forEach { picks.select(it.uid.toString()) }
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(SCALE.toFloat(), fontScale)) {
                LogDateTheme(dynamicColor = false) {
                    LibraryScreenContent(
                        state =
                            LibraryUiState.Content(
                                listOf(LibraryGridGroup(YearMonth(2026, 12), photos + video + page)),
                                photos.size + 2,
                            ),
                        onItemClick = {},
                        onOpenPostcards = {},
                        picks = picks,
                        pickActions = { items ->
                            libraryPickActions(
                                picked = items,
                                onShare = {},
                                onWrite = {},
                                onAddToJournal = {},
                                onMakePostcard = {},
                                onMakeCarousel = { carousels += it.photoIds() },
                            )
                        },
                    )
                }
            }
        }
        waitForIdle()
        test()
        if (name != null) {
            // Pictures load on other threads, which the test clock doesn't wait for.
            Thread.sleep(PICTURE_LOAD_MS)
            waitForIdle()
            val output = File("build/reports/library-picks/$name.png")
            output.parentFile.mkdirs()
            output.writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
        }
    }

    private fun item(
        uri: String,
        isVideo: Boolean = false,
        noteIds: List<Uuid> = emptyList(),
    ) = LibraryMediaItem(Uuid.random(), uri, isVideo, Instant.parse("2026-12-20T12:00:00Z"), noteIds = noteIds)

    private companion object {
        const val SCALE = 2
        const val PICTURE_LOAD_MS = 900L

        val pictures: List<File> =
            System.getenv("LOGDATE_SCENE_PHOTOS")?.let { folder ->
                File(folder)
                    .listFiles()
                    .orEmpty()
                    .filter { it.extension == "jpg" }
                    .sorted()
            } ?: List(6) { File("../../../app/android-main/src/debug/assets/sample_note_photo.jpg").canonicalFile }
    }
}
