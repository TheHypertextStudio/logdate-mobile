package app.logdate.feature.library.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The Library fills its panel in every state, so a phone never shows it as an empty surface. */
@OptIn(ExperimentalTestApi::class)
class LibraryLayoutTest {
    @Test
    fun `a loading library shows that it is loading`() =
        runDesktopComposeUiTest(width = 411, height = 900) {
            setContent { LogDateTheme { LibraryScreenContent(LibraryUiState.Loading, {}) } }
            onNodeWithTag(LIBRARY_LOADING_TAG).assertIsDisplayed()
        }

    @Test
    fun `a library with photos lays its grid out with real height`() =
        runDesktopComposeUiTest(width = 411, height = 900) {
            val items =
                List(12) { index ->
                    LibraryMediaItem(
                        uid = Uuid.random(),
                        uri = "file:///photo-$index.jpg",
                        thumbnailUri = null,
                        isVideo = false,
                        timestamp = Instant.parse("2026-12-0${index % 9 + 1}T12:00:00Z"),
                    )
                }
            val state = LibraryUiState.Content(listOf(LibraryGridGroup("December 2026", items)), totalCount = items.size)
            setContent { LogDateTheme { LibraryScreenContent(state, {}) } }
            val header = onNodeWithText("December 2026").assertIsDisplayed().getBoundsInRoot()
            assertTrue(header.bottom - header.top > 0.dp)
        }
}
