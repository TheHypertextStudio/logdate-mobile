@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.core.settings.navigation.AccountSettingsRoute
import app.logdate.feature.core.settings.navigation.PeopleSettingsRoute
import app.logdate.feature.core.settings.navigation.PrivacySettingsRoute
import app.logdate.feature.core.settings.navigation.SettingsCategory
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val PANE_WIDTH = 360
private const val PANE_HEIGHT = 900

/**
 * The Settings overview is the one Settings list. It marks the open category, keeps it in view
 * and lists the same rows for the same person whether it fills the window or sits beside a page.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsOverviewSelectionTest {
    @Test
    fun `the open category's row is selected and no other row is`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            setContent { OverviewList(selectedSection = "privacy") }

            onNode(hasText("Privacy & Security") and hasClickAction()).assertIsSelected()
            onNodeWithText("Memories").assertIsNotSelected()
            onAllNodes(isSelectable() and isSelected()).assertCountEquals(1)
        }

    @Test
    fun `with no category open no row is selectable so the list is not announced as a selection`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            setContent { OverviewList(selectedSection = null) }

            onAllNodes(isSelectable()).assertCountEquals(0)
            onNode(hasText("Privacy & Security") and hasClickAction()).assertExists()
        }

    @Test
    fun `a row that is not a settings category is never selected`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            setContent { OverviewList(selectedSection = "account") }

            onNode(hasText("Profile") and hasClickAction())
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
        }

    @Test
    fun `choosing another category's row opens that category`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            var opened: NavKey? = null
            setContent {
                OverviewList(selectedSection = "account", onOpen = { opened = it })
            }

            onNode(hasText("Privacy & Security") and hasClickAction()).assertIsNotSelected().performClick()

            assertEquals(PrivacySettingsRoute, opened)
        }

    @Test
    fun `signed in the overview lists Account and Devices`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            setContent { OverviewList(selectedSection = "privacy", isAuthenticated = true) }

            onNodeWithText("Account").assertExists()
            onNodeWithText("Devices").assertExists()
        }

    @Test
    fun `signed out the overview lists neither Account nor Devices`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            setContent { OverviewList(selectedSection = "privacy", isAuthenticated = false) }

            onAllNodesWithText("Account").assertCountEquals(0)
            onAllNodesWithText("Devices").assertCountEquals(0)
        }

    @Test
    fun `signed out a direct link to Account keeps its row listed and selected without Devices`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            setContent { OverviewList(selectedSection = "account", isAuthenticated = false) }

            onNodeWithText("Account").assertIsSelected()
            onAllNodesWithText("Devices").assertCountEquals(0)
        }

    @Test
    fun `signed out a direct link to Devices keeps its row listed and selected without Account`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            setContent { OverviewList(selectedSection = "devices", isAuthenticated = false) }

            onNodeWithText("Devices").assertIsSelected()
            onAllNodesWithText("Account").assertCountEquals(0)
        }

    @Test
    fun `People is not listed while it is off even when a People page is open`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            setContent { OverviewList(selectedSection = "people", showPeople = false) }

            onAllNodesWithText("People").assertCountEquals(0)
            onAllNodes(isSelectable() and isSelected()).assertCountEquals(0)
        }

    @Test
    fun `People is listed and opens People settings while it is on`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            var opened: NavKey? = null
            setContent { OverviewList(selectedSection = "account", showPeople = true, onOpen = { opened = it }) }

            onNodeWithText("People").assertIsNotSelected().performClick()

            assertEquals(PeopleSettingsRoute, opened)
        }

    @Test
    fun `Events is not listed while Events is deferred`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            setContent { OverviewList(selectedSection = "account", showPeople = true, showEvents = false) }

            onAllNodesWithText("Events").assertCountEquals(0)
        }

    @Test
    fun `the selected People row follows the stored switch once it is read`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 2400) {
            val flags = StoredPeopleFlag(initial = null)
            val switches = featureSwitches(flags)
            setContent {
                ResumedLifecycle {
                    val rows = rememberOptionalSettingsRows(switches)
                    OverviewList(selectedSection = "people", showPeople = rows.people, showEvents = rows.events)
                }
            }
            onAllNodesWithText("People").assertCountEquals(0)

            runOnIdle { flags.set(enabled = true) }
            onNodeWithText("People").assertIsSelected()

            runOnIdle { flags.set(enabled = false) }
            onAllNodesWithText("People").assertCountEquals(0)
        }

    @Test
    fun `a row that appears below the selection leaves the scroll position alone`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 480) {
            var showPeople by mutableStateOf(false)
            setContent { OverviewList(selectedSection = "account", showPeople = showPeople) }
            onNode(hasScrollToNodeAction()).performScrollToNode(hasText("About LogDate"))
            onNodeWithText("About LogDate").assertIsDisplayed()

            runOnIdle { showPeople = true }

            onNodeWithText("About LogDate").assertIsDisplayed()
        }

    @Test
    fun `the list scrolls to the open category when it opens and when it changes`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 480) {
            var section by mutableStateOf("about")
            setContent { OverviewList(selectedSection = section) }

            onNodeWithText("About LogDate").assertIsDisplayed().assertIsSelected()

            runOnIdle { section = "memories" }
            waitForIdle()

            onNodeWithText("Memories").assertIsDisplayed().assertIsSelected()
        }

    @Test
    fun `the list scrolls to a row inside a group that is taller than the window`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 480) {
            setContent { OverviewList(selectedSection = "library") }

            onNodeWithText("Your library").assertIsDisplayed().assertIsSelected()
        }

    @Test
    fun `the overview lists the categories in the order of the declared listing`() =
        runDesktopComposeUiTest(width = PANE_WIDTH, height = 4000) {
            val titles = mutableListOf<Pair<SettingsCategory, String>>()
            setContent {
                settingsOverviewOrder.forEach { titles += it to settingsCategoryTitle(it) }
                OverviewList(
                    selectedSection = null,
                    isAuthenticated = true,
                    showPeople = true,
                    showEvents = true,
                    showWatch = true,
                )
            }

            val tops =
                titles.map { (category, title) ->
                    category to onNode(hasText(title) and hasClickAction()).fetchSemanticsNode().boundsInRoot.top
                }
            assertEquals(tops.sortedBy { it.second }.map { it.first }, settingsOverviewOrder)
        }

    @Test
    fun `the first listed category is the first row the overview lists for each person`() {
        fun visibility(
            authenticated: Boolean = false,
            events: Boolean = false,
            people: Boolean = false,
            watch: Boolean = false,
        ) = SettingsCategoryVisibility(authenticated, events, people, watch)

        assertEquals(SettingsCategory.Memories, visibility().firstListed())
        assertEquals(
            SettingsCategory.Memories,
            visibility(authenticated = true, events = true, people = true, watch = true).firstListed(),
        )
        assertEquals(
            settingsOverviewOrder.filter { visibility().isListed(it, selectedSection = null) }.first(),
            visibility().firstListed(),
        )
        assertTrue(visibility().isListed(SettingsCategory.Account, selectedSection = "account"))
    }

    @Test
    fun `the identity card and long rows stay inside a 280dp pane`() =
        runDesktopComposeUiTest(width = 320, height = 6000) {
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                        Box(Modifier.width(280.dp).fillMaxHeight()) {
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
                                userProfile =
                                    UserProfile(
                                        name = "Alexandria Rivera-Montgomery",
                                        username = "alexandria",
                                        isAuthenticated = true,
                                    ),
                                selectedSection = "memories",
                                deviceCards = { Text("Test watch device") },
                            )
                        }
                    }
                }
            }

            listOf(
                "Alexandria Rivera-Montgomery",
                "Edit profile",
                "Test watch device",
                "Memories",
                "About LogDate",
            ).forEach { text ->
                val nodes = onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes()
                assertTrue(nodes.isNotEmpty(), "$text is not shown")
                val bounds = nodes.first().boundsInRoot
                assertTrue(
                    bounds.left >= 0f && bounds.right <= 280f,
                    "$text spans ${bounds.left}..${bounds.right} in a 280dp pane",
                )
            }
        }
}

@Composable
private fun OverviewList(
    selectedSection: String?,
    isAuthenticated: Boolean = true,
    showPeople: Boolean = false,
    showEvents: Boolean = false,
    showWatch: Boolean = false,
    onOpen: (NavKey) -> Unit = {},
) {
    LogDateTheme(dynamicColor = false, darkTheme = false) {
        SettingsOverviewContent(
            onBack = {},
            onNavigateToProfile = {},
            onNavigateToAccount = { onOpen(AccountSettingsRoute) },
            onNavigateToDevices = {},
            onNavigateToWatch = if (showWatch) ({}) else null,
            onNavigateToReset = {},
            onNavigateToLocation = {},
            onNavigateToPrivacy = { onOpen(PrivacySettingsRoute) },
            onNavigateToMemories = {},
            onNavigateToPeopleSettings = { onOpen(PeopleSettingsRoute) },
            onNavigateToSync = {},
            onNavigateToExport = {},
            userProfile = UserProfile(name = "Alex Rivera", username = "alex", isAuthenticated = isAuthenticated),
            showEventsSettings = showEvents,
            showPeopleSettings = showPeople,
            selectedSection = selectedSection,
        )
    }
}
