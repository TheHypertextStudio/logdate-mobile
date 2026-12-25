package app.logdate.feature.library.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.feature.library.fakes.fakeCanvas
import app.logdate.feature.library.fakes.fakeSticker
import app.logdate.ui.common.MultiSelectState
import app.logdate.ui.common.SELECTION_BAR_TAG
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Postcards, carousels and stickers among the photos in the Library. */
@OptIn(ExperimentalTestApi::class)
class LibraryCanvasesTest {
    private val day = Instant.parse("2026-12-20T12:00:00Z")
    private val photo = LibraryMediaItem(Uuid.random(), "file:///photo.jpg", isVideo = false, day, shape = 1f)
    private val postcard = canvas(isCarousel = false)
    private val carousel = canvas(isCarousel = true)
    private val sticker = fakeSticker(day).let { LibraryMediaItem(it.id, "", isVideo = false, day, shape = 1f, sticker = it) }
    private val picks = MultiSelectState()
    private val openedCanvases = mutableListOf<Uuid>()
    private val openedMedia = mutableListOf<Uuid>()
    private var newPostcards = 0

    @Test
    fun `a tap opens a postcard or carousel and not the photo viewer`() =
        library {
            tile("Postcard").performClick()
            tile("Carousel").performClick()
            tile("Photo").performClick()

            assertEquals(listOf(postcard.uid, carousel.uid), openedCanvases)
            assertEquals(listOf(photo.uid), openedMedia)
        }

    @Test
    fun `a sticker opens in the photo viewer`() =
        library {
            tile("Sticker from").performClick()

            assertEquals(listOf(sticker.uid), openedMedia)
            assertEquals(emptyList(), openedCanvases)
        }

    @Test
    fun `holding a postcard or a sticker picks nothing`() =
        library {
            tile("Postcard").performTouchInput { longClick() }
            tile("Sticker from").performTouchInput { longClick() }

            assertTrue(picks.selectedIds.isEmpty())
            onNodeWithTag(SELECTION_BAR_TAG).assertDoesNotExist()
        }

    @Test
    fun `a postcard takes no taps while photos are picked`() =
        library {
            tile("Photo").performTouchInput { longClick() }

            tile("Postcard").assertIsNotEnabled().performClick()
            assertEquals(emptyList(), openedCanvases)
            assertEquals(setOf(photo.uid.toString()), picks.selectedIds)
        }

    @Test
    fun `an empty postcard starts from the top of the Library`() =
        library {
            onNodeWithText("New postcard").assertIsDisplayed().performClick()

            assertEquals(1, newPostcards)
        }

    private fun ComposeUiTest.tile(kind: String) =
        onNode(hasClickAction() and hasAnyDescendant(hasContentDescription(kind, substring = true)), useUnmergedTree = true)

    private fun library(test: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(width = 411, height = 860) {
            setContent {
                LogDateTheme {
                    LibraryScreenContent(
                        state =
                            LibraryUiState.Content(
                                listOf(LibraryGridGroup(YearMonth(2026, 12), listOf(photo, postcard, carousel, sticker))),
                                4,
                            ),
                        onItemClick = openedMedia::add,
                        onOpenCanvas = openedCanvases::add,
                        onNewPostcard = { newPostcards++ },
                        picks = picks,
                    )
                }
            }
            test()
        }

    private fun canvas(isCarousel: Boolean): LibraryMediaItem {
        val cover = fakeCanvas(day, isCarousel = isCarousel)
        return LibraryMediaItem(cover.id, "", isVideo = false, day, shape = cover.shape, canvas = cover)
    }
}
