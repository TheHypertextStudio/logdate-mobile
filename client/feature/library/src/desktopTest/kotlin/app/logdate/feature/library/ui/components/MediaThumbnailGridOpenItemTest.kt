package app.logdate.feature.library.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The grid marks the item open beside it and shows where it is. */
@OptIn(ExperimentalTestApi::class)
class MediaThumbnailGridOpenItemTest {
    private var items by mutableStateOf(List(28) { photo(day = 28 - it) })
    private var openItem by mutableStateOf<Uuid?>(null)

    @Test
    fun `the open item is marked and scrolls into view`() =
        grid {
            photoOn(2).assertDoesNotExist()
            openItem = items[26].uid
            waitForIdle()

            photoOn(2).assertIsDisplayed()
            assertEquals(true, photoOn(2).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))
            assertEquals(null, photoOn(3).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))
        }

    @Test
    fun `photos arriving leave the grid where the person scrolled it`() =
        grid {
            openItem = items[26].uid
            waitForIdle()
            repeat(4) { onNodeWithTag(GRID).performTouchInput { swipeDown() } }
            waitForIdle()
            photoOn(28).assertIsDisplayed()

            items = items + photo(day = 1, hour = 6)
            waitForIdle()
            photoOn(28).assertIsDisplayed()
        }

    private fun ComposeUiTest.photoOn(day: Int) = onNodeWithContentDescription("December $day, 2026", substring = true)

    private fun photo(
        day: Int,
        hour: Int = 12,
    ) = LibraryMediaItem(
        uid = Uuid.random(),
        uri = "file:///photo-$day-$hour.jpg",
        isVideo = false,
        timestamp = Instant.parse("2026-12-${day.toString().padStart(2, '0')}T${hour.toString().padStart(2, '0')}:00:00Z"),
        shape = 1f,
    )

    private fun grid(test: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(width = 411, height = 600) {
            setContent {
                LogDateTheme {
                    MediaThumbnailGrid(
                        groups = listOf(LibraryGridGroup(YearMonth(2026, 12), items)),
                        onItemClick = {},
                        modifier = Modifier.testTag(GRID),
                        openItem = openItem,
                    )
                }
            }
            waitForIdle()
            test()
        }

    private companion object {
        const val GRID = "grid"
    }
}
