@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldablePosture
import app.logdate.ui.foldable.provideFoldableLayoutInfo
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WINDOW_WIDTH = 1440
private const val WINDOW_HEIGHT = 500

private val bookPosture =
    FoldableLayoutInfo(
        isFoldable = true,
        posture = FoldablePosture.Book,
        hinge =
            FoldableHingeInfo(
                orientation = FoldableHingeOrientation.Vertical,
                state = FoldableHingeState.HalfOpened,
                occlusionType = FoldableOcclusionType.Full,
                bounds =
                    FoldableHingeBounds(
                        left = 708.dp,
                        top = 0.dp,
                        right = 732.dp,
                        bottom = WINDOW_HEIGHT.dp,
                        width = 24.dp,
                        height = WINDOW_HEIGHT.dp,
                    ),
                isSeparating = true,
            ),
    )

/**
 * The overview is one list. A hinge never divides it between a start and an end column; the
 * Settings scene decides whether a page sits beside the whole list.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsOverviewSingleListTest {
    @Test
    fun `in book posture the overview stays one column from the identity card to About`() =
        runDesktopComposeUiTest(width = WINDOW_WIDTH, height = 3000) {
            setContent { SettingsOverviewInPosture(book = true) }

            val identity = onNodeWithText("Edit profile").fetchSemanticsNode().boundsInRoot
            val library = onNodeWithText("Your library").fetchSemanticsNode().boundsInRoot
            val about = onNodeWithText("About LogDate").fetchSemanticsNode().boundsInRoot
            assertEquals(library.left, about.left, "Personal and About rows share one column")
            assertTrue(identity.top < library.top && library.top < about.top, "rows read top to bottom in one list")
        }

    @Test
    fun `in book posture the last row of the list scrolls into view`() =
        runDesktopComposeUiTest(width = WINDOW_WIDTH, height = WINDOW_HEIGHT) {
            setContent { SettingsOverviewInPosture(book = true) }

            onNode(hasScrollToNodeAction()).performScrollToNode(hasText("About LogDate"))
            onNodeWithText("About LogDate").assertIsDisplayed()
        }

    @Test
    fun `compact overview places device cards before personal settings without a duplicate row`() =
        runDesktopComposeUiTest(width = 411, height = 1600) {
            setContent { SettingsOverviewInPosture(book = false) }

            val card = onNodeWithText("Test watch device").fetchSemanticsNode().boundsInRoot
            val library = onNodeWithText("Your library").fetchSemanticsNode().boundsInRoot
            assertTrue(card.top < library.top)
            onNodeWithText("Watch").assertDoesNotExist()
        }

    @Test
    fun `device card replaces the watch row`() =
        runDesktopComposeUiTest(width = WINDOW_WIDTH, height = WINDOW_HEIGHT) {
            setContent { SettingsOverviewInPosture() }

            onNodeWithText("Test watch device").assertExists()
            onNodeWithText("Watch").assertDoesNotExist()
        }

    @Test
    fun `without device cards the existing watch row remains`() =
        runDesktopComposeUiTest(width = WINDOW_WIDTH, height = WINDOW_HEIGHT) {
            setContent { SettingsOverviewInPosture(withCards = false) }

            onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Watch"))
            onNodeWithText("Watch").assertIsDisplayed()
            onNodeWithText("Test watch device").assertDoesNotExist()
        }
}

@Composable
private fun SettingsOverviewInPosture(
    withCards: Boolean = true,
    book: Boolean = true,
) {
    provideFoldableLayoutInfo(if (book) bookPosture else FoldableLayoutInfo()) {
        LogDateTheme(dynamicColor = false, darkTheme = false) {
            SettingsOverviewContent(
                onBack = {},
                onNavigateToProfile = {},
                onNavigateToAccount = {},
                onNavigateToDevices = {},
                onNavigateToWatch = {},
                onNavigateToReset = {},
                onNavigateToLocation = {},
                onNavigateToPrivacy = {},
                onNavigateToMemories = {},
                onNavigateToSync = {},
                onNavigateToExport = {},
                userProfile = UserProfile(name = "Alex Rivera", username = "alex", isAuthenticated = true),
                deviceCards =
                    if (withCards) {
                        { Text("Test watch device") }
                    } else {
                        null
                    },
            )
        }
    }
}
