package app.logdate.feature.onboarding.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.media.MediaObject
import app.logdate.client.permissions.MediaLibraryPermissionState
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Screen readers, switches and keyboards pick photos through these semantics, not through touch. */
@OptIn(ExperimentalTestApi::class)
class MemorySelectionAccessibilityTest {
    @Test
    fun `photos and videos are named checkboxes that can be selected without touch`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val at = Instant.parse("2025-03-13T15:30:00Z")
            val toggled = mutableListOf<String>()
            setContent {
                LogDateTheme(dynamicColor = false) {
                    MemorySelectionScreen(
                        uiState =
                            MemorySelectionUiState(
                                allMemories =
                                    listOf(
                                        MediaObject.Image("photo", 1, "a.jpg", at),
                                        MediaObject.Video("b.mp4", "video", 1, at, 3.seconds),
                                    ),
                                selectedMemoryIds = setOf("video"),
                                isLoading = false,
                            ),
                        onBack = {},
                        onContinue = {},
                        onToggleMemorySelection = { toggled += it },
                        onLoadMoreMemories = {},
                        onRefreshMemories = {},
                        permissionState = MediaLibraryPermissionState(true, false, false, {}),
                    )
                }
            }
            val isCheckbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
            onNode(isCheckbox and hasContentDescription("Video, ", substring = true)).assertIsOn()
            onNode(isCheckbox and hasContentDescription("Photo, ", substring = true))
                .assertIsOff()
                .performSemanticsAction(SemanticsActions.OnClick)
            assertEquals(listOf("photo"), toggled)
        }
}
