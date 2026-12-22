package app.logdate.feature.library.ui.pick

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.feature.library.ui.LibraryScreenContent
import app.logdate.feature.library.ui.LibraryUiState
import app.logdate.ui.common.MultiSelectState
import app.logdate.ui.common.SELECTION_BAR_TAG
import app.logdate.ui.common.SelectionAction
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Picking items in the Library by touch, mouse, keyboard and screen reader. */
@OptIn(ExperimentalTestApi::class)
class LibraryPickingTest {
    // One item a day, newest first, so each has its own description.
    private val items =
        List(20) { index ->
            LibraryMediaItem(
                uid = Uuid.random(),
                uri = "file:///photo-$index.jpg",
                isVideo = false,
                timestamp = Instant.parse("2026-12-${(28 - index).toString().padStart(2, '0')}T12:00:00Z"),
            )
        }
    private val picks = MultiSelectState()
    private val opened = mutableListOf<Uuid>()
    private val shared = mutableListOf<List<Uuid>>()

    private fun library(
        width: Int = 411,
        height: Int = 900,
        test: ComposeUiTest.() -> Unit,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        setContent {
            LogDateTheme {
                LibraryScreenContent(
                    state = LibraryUiState.Content(listOf(LibraryGridGroup(YearMonth(2026, 12), items)), items.size),
                    onItemClick = opened::add,
                    picks = picks,
                    pickActions = { picked ->
                        listOf(SelectionAction("Share", PlatformIcons.share()) { shared += picked.map { it.uid } })
                    },
                )
            }
        }
        test()
    }

    private fun ComposeUiTest.photo(index: Int) = onNodeWithContentDescription("${28 - index}, 2026", substring = true)

    @Test
    fun `a tap opens a photo when nothing is picked`() =
        library {
            photo(0).performClick()
            assertEquals(listOf(items[0].uid), opened)
            onNodeWithTag(SELECTION_BAR_TAG).assertDoesNotExist()
        }

    @Test
    fun `holding picks and then a tap picks more in order`() =
        library {
            photo(3).performTouchInput { longClick() }
            photo(1).performClick()
            photo(0).performClick()
            onNodeWithText("3 selected").assertIsDisplayed()
            onNodeWithText("Share").performClick()
            assertEquals(listOf(listOf(items[3].uid, items[1].uid, items[0].uid)), shared)
            assertEquals(emptyList(), opened)
        }

    @Test
    fun `holding a picked photo again keeps it picked`() =
        library {
            repeat(2) { photo(1).performTouchInput { longClick() } }
            onNodeWithText("1 selected").assertIsDisplayed()
        }

    @Test
    fun `picking moves nothing in the grid`() =
        library {
            val before = photo(4).fetchSemanticsNode().positionInRoot
            photo(0).performTouchInput { longClick() }
            waitForIdle()
            assertEquals(before, photo(4).fetchSemanticsNode().positionInRoot)
        }

    @Test
    fun `unpicking the last photo goes back to opening photos`() =
        library {
            photo(1).performTouchInput { longClick() }
            photo(1).performClick()
            waitForIdle()
            onNodeWithTag(SELECTION_BAR_TAG).assertDoesNotExist()
            photo(1).performClick()
            assertEquals(listOf(items[1].uid), opened)
        }

    @Test
    fun `a photo picked from under the bar scrolls clear of it`() =
        library(height = 560) {
            val low = items.indices.last { index -> runCatching { photo(index).assertIsDisplayed() }.isSuccess }
            photo(low).performTouchInput { longClick(topCenter) }
            waitForIdle()
            assertTrue(photo(low).getBoundsInRoot().bottom <= onNodeWithTag(SELECTION_BAR_TAG).getBoundsInRoot().top)
        }

    @Test
    fun `right click picks with a mouse`() =
        library(width = 1280, height = 800) {
            photo(2).performMouseInput { rightClick() }
            onNodeWithText("Select").performClick()
            onNodeWithText("1 selected").assertIsDisplayed()
        }

    @Test
    fun `escape unpicks everything`() =
        library(width = 1280, height = 800) {
            photo(2).performTouchInput { longClick() }
            photo(2).performSemanticsAction(SemanticsActions.RequestFocus)
            photo(2).performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            onNodeWithTag(SELECTION_BAR_TAG).assertDoesNotExist()
        }

    @Test
    fun `a screen reader can pick and hears what is picked`() =
        library {
            photo(2).performSemanticsAction(SemanticsActions.OnLongClick)
            photo(2).assertIsSelected()
            photo(1).assertIsNotSelected()
        }

    @Test
    fun `picks that left the Library are dropped`() =
        library {
            picks.select(Uuid.random().toString())
            waitForIdle()
            assertEquals(emptySet(), picks.selectedIds)
        }
}
