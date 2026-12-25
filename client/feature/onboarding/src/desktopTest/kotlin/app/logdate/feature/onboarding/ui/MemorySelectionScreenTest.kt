package app.logdate.feature.onboarding.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.media.MediaObject
import app.logdate.client.permissions.MediaLibraryPermissionState
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class MemorySelectionScreenTest {
    private val toggled = mutableListOf<String>()
    private var reloads = 0

    private val isPhoto = isToggleable() and hasContentDescription("Photo, ", substring = true)

    @Test
    fun `photos that could not be loaded can be asked for again on a phone`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            show(MemorySelectionUiState(isLoading = false, loadFailed = true, hasMoreMemories = false))
            waitForIdle()
            val before = reloads

            onNodeWithTag(MEMORY_SELECTION_STATUS_ACTION_TAG).assertIsDisplayed().performClick()

            runOnIdle { assertEquals(before + 1, reloads) }
        }

    @Test
    fun `holding a photo shows it larger and leaves it unpicked`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            show(onePhoto)

            onNode(isPhoto).performTouchInput { down(center) }
            mainClock.advanceTimeBy(1_000)
            val title = onNodeWithText("Select Memories").fetchSemanticsNode().boundsInRoot
            val close = onNodeWithContentDescription("Close").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(close.top >= title.bottom, "The page's top bar covers the close button")

            onNode(isPhoto).performTouchInput { up() }
            waitForIdle()
            onNodeWithContentDescription("Close").assertDoesNotExist()
            assertEquals(emptyList(), toggled)
        }

    @Test
    fun `tapping a photo picks it`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            show(onePhoto)

            onNode(isPhoto).performClick()

            runOnIdle { assertEquals(listOf("photo"), toggled) }
        }

    private val onePhoto =
        MemorySelectionUiState(
            allMemories = listOf(MediaObject.Image("photo", 1, "a.jpg", Instant.parse("2025-03-13T15:30:00Z"))),
            isLoading = false,
            hasMoreMemories = false,
        )

    private fun ComposeUiTest.show(state: MemorySelectionUiState) =
        setContent {
            LogDateTheme(dynamicColor = false) {
                MemorySelectionScreen(
                    uiState = state,
                    onBack = {},
                    onContinue = {},
                    onToggleMemorySelection = { toggled += it },
                    onLoadMoreMemories = {},
                    onRefreshMemories = { reloads++ },
                    permissionState = MediaLibraryPermissionState(true, false, false, {}),
                )
            }
        }
}
