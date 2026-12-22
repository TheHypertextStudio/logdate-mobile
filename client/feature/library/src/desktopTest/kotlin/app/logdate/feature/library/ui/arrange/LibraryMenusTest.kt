package app.logdate.feature.library.ui.arrange

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryGroupTitle
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.feature.library.ui.LibraryPhotoSize
import app.logdate.feature.library.ui.LibraryScreenContent
import app.logdate.feature.library.ui.LibraryUiState
import app.logdate.ui.common.MultiSelectState
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class LibraryMenusTest {
    private val photo = LibraryMediaItem(Uuid.random(), "missing", isVideo = false, Instant.parse("2026-12-20T12:00:00Z"))
    private val picks = MultiSelectState()
    private var menus by mutableStateOf(
        LibraryMenuState(orders = LibraryOrder.entries, kinds = listOf(LibraryKind.Photo, LibraryKind.Handwriting)),
    )
    private var photoSize by mutableStateOf(LibraryPhotoSize.Medium)

    @Test
    fun `choosing place groups by place`() =
        library {
            onNodeWithTag(LibraryMenuTags.ORDER).performClick()
            choice("Date").assertIsSelected()
            choice("Place").performClick()
            waitForIdle()

            assertEquals(LibraryOrder.Place, menus.order)
            onNodeWithText("Ocean Beach").assertIsDisplayed()
            onNode(isPopup()).assertDoesNotExist()
        }

    @Test
    fun `the order menu also changes how big photos are`() =
        library {
            onNodeWithTag(LibraryMenuTags.ORDER).performClick()
            choice("Medium photos").assertIsSelected()
            choice("Large photos").performClick()
            assertEquals(LibraryPhotoSize.Large, photoSize)
        }

    @Test
    fun `choosing a kind and then everything again`() =
        library {
            onNodeWithTag(LibraryMenuTags.KIND).performClick()
            choice("Handwriting").performClick()
            waitForIdle()
            assertEquals(LibraryKind.Handwriting, menus.kind)

            onNodeWithTag(LibraryMenuTags.KIND).performClick()
            choice("Everything").performClick()
            assertEquals(null, menus.kind)
        }

    @Test
    fun `there is no kind menu for one kind`() {
        menus = LibraryMenuState(kinds = listOf(LibraryKind.Photo))
        library {
            onNodeWithTag(LibraryMenuTags.KIND).assertDoesNotExist()
            onNodeWithTag(LibraryMenuTags.ORDER).performClick()
            onNodeWithText("Place").assertDoesNotExist()
        }
    }

    @Test
    fun `picked things stay on screen because the menus wait`() {
        picks.select(photo.uid.toString())
        library {
            onNodeWithTag(LibraryMenuTags.ORDER).assertIsNotEnabled()
            onNodeWithTag(LibraryMenuTags.KIND).assertIsNotEnabled()
        }
    }

    private fun ComposeUiTest.choice(label: String) = onNode(hasText(label) and hasAnyAncestor(isPopup()))

    private fun library(test: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    val title =
                        when (menus.order) {
                            LibraryOrder.Date -> LibraryGroupTitle.Month(YearMonth(2026, 12))
                            LibraryOrder.Place -> LibraryGroupTitle.Place("Ocean Beach")
                        }
                    LibraryScreenContent(
                        state = LibraryUiState.Content(listOf(LibraryGridGroup(title, listOf(photo))), 1, menus = menus),
                        onItemClick = {},
                        picks = picks,
                        photoSize = photoSize,
                        onPhotoSizeChange = { photoSize = it },
                        onOrderChange = { menus = menus.copy(order = it) },
                        onKindChange = { menus = menus.copy(kind = it) },
                    )
                }
            }
            waitForIdle()
            test()
        }
}
