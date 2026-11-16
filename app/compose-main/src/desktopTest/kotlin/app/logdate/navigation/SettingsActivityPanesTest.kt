@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.feature.core.settings.ui.SettingsOverviewContent
import app.logdate.feature.core.settings.ui.UserProfile
import app.logdate.navigation.scenes.SettingsActivityLayout
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldablePaneBounds
import app.logdate.ui.foldable.FoldableSplitLayout
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val TWO_PANES = "settings_activity_two_pane"

/**
 * The Settings overview is the list pane. These tests place the real overview with a page beside it
 * and check what is drawn where.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsActivityPanesTest {
    @Test
    fun bookPostureRootShowsTheWholeListBesideTheFoldAndAPageOnTheOtherSide() =
        runDesktopComposeUiTest(width = 1000, height = 900) {
            setContent { Panes(split = book(490, 510), selected = "memories") }

            val list = onNodeWithTag(LIST).fetchSemanticsNode().boundsInRoot
            val page = onNodeWithTag(PAGE).fetchSemanticsNode().boundsInRoot
            assertTrue(list.right <= 490f, "the list stays on the start side of the hinge")
            assertTrue(page.left >= 510f, "the page stays on the end side of the hinge")
            onNodeWithText("Memories").assertIsSelected()
            onNodeWithText("Edit profile").assertExists()
        }

    @Test
    fun nothingIsDrawnAcrossTheHinge() =
        runDesktopComposeUiTest(width = 1000, height = 900) {
            setContent { Panes(split = book(490, 510), selected = "memories") }

            listOf(LIST, PAGE).forEach { tag ->
                val bounds = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
                assertTrue(bounds.right <= 490f || bounds.left >= 510f, "$tag crosses the hinge")
            }
        }

    @Test
    fun hingelessWideWindowShowsTheListBesideThePage() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            setContent { Panes(selected = "privacy") }

            onAllNodesWithTag(TWO_PANES).assertCountEquals(1)
            val list = onNodeWithTag(LIST).fetchSemanticsNode().boundsInRoot
            val page = onNodeWithTag(PAGE).fetchSemanticsNode().boundsInRoot
            assertTrue(list.right <= page.left)
            onNode(hasText("Privacy & Security") and hasClickAction()).assertIsSelected()
            onAllNodes(isSelectable() and isSelected()).assertCountEquals(1)
        }

    @Test
    fun compactWindowIsOneColumnWithNoSelectedRowAndNoSecondPane() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent { Panes(selected = null, withPage = false) }

            onAllNodesWithTag(TWO_PANES).assertCountEquals(0)
            onAllNodesWithTag(PAGE).assertCountEquals(0)
            onAllNodes(isSelectable()).assertCountEquals(0)
            assertEquals(411f, onNodeWithTag(LIST).fetchSemanticsNode().boundsInRoot.width)
        }

    @Test
    fun largeTextFallsBackToOnePane() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            setContent { Panes(selected = "privacy", fontScale = 2f) }

            onAllNodesWithTag(TWO_PANES).assertCountEquals(0)
            onAllNodesWithTag(LIST).assertCountEquals(0)
            onAllNodesWithTag(PAGE).assertCountEquals(1)
        }

    @Test
    fun rightToLeftPutsTheListOnTheRightOfTheHinge() =
        runDesktopComposeUiTest(width = 1000, height = 900) {
            setContent { Panes(split = book(490, 510), selected = "memories", rtl = true) }

            val list = onNodeWithTag(LIST).fetchSemanticsNode().boundsInRoot
            val page = onNodeWithTag(PAGE).fetchSemanticsNode().boundsInRoot
            assertTrue(list.left >= 510f, "the list is at the start side, on the right")
            assertTrue(page.right <= 490f)
        }

    @Test
    fun theRootAloneWithRoomForTwoPanesReportsThatTwoPanesWereLaidOut() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            var laidOut = 0
            setContent { Panes(selected = null, withPage = false, onTwoPanes = { laidOut++ }) }
            waitForIdle()

            assertEquals(1, laidOut)
            onAllNodesWithTag(PAGE).assertCountEquals(0)
            onAllNodesWithTag(TWO_PANES).assertCountEquals(1)
        }

    private fun book(
        hingeLeft: Int,
        hingeRight: Int,
    ) = FoldableSplitLayout.Vertical(
        pane(0, 0, hingeLeft, 900),
        pane(hingeRight, 0, 1000, 900),
        FoldableHingeBounds(hingeLeft.dp, 0.dp, hingeRight.dp, 900.dp, (hingeRight - hingeLeft).dp, 900.dp),
    )

    private fun pane(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) = FoldablePaneBounds(left.dp, top.dp, right.dp, bottom.dp, (right - left).dp, (bottom - top).dp)
}

private const val LIST = "settings_list"
private const val PAGE = "settings_page"

@Composable
private fun Panes(
    selected: String?,
    split: FoldableSplitLayout = FoldableSplitLayout.None,
    fontScale: Float = 1f,
    rtl: Boolean = false,
    withPage: Boolean = true,
    onTwoPanes: () -> Unit = {},
) {
    LogDateTheme(dynamicColor = false, darkTheme = false) {
        CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, fontScale),
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
            SettingsActivityLayout(
                supportsDualPane = true,
                foldableSplitLayout = split,
                categories = {
                    SettingsOverviewContent(
                        onBack = {},
                        onNavigateToProfile = {},
                        onNavigateToAccount = {},
                        onNavigateToDevices = {},
                        onNavigateToReset = {},
                        onNavigateToLocation = {},
                        onNavigateToPrivacy = {},
                        onNavigateToMemories = {},
                        onNavigateToSync = {},
                        onNavigateToExport = {},
                        userProfile = UserProfile(name = "Alex Rivera", username = "alex", isAuthenticated = true),
                        selectedSection = selected,
                        modifier = Modifier.testTag(LIST),
                    )
                },
                detail = if (withPage) ({ Box(Modifier.fillMaxSize().testTag(PAGE)) }) else null,
                onTwoPanes = onTwoPanes,
            )
        }
    }
}
