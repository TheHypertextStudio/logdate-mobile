package app.logdate.ui.workspace

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import app.logdate.ui.GESTURE_BAR
import app.logdate.ui.STATUS_BAR
import app.logdate.ui.WithPhoneSystemBars
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** On phones a map fills the screen behind the app bar, with the list of places over it. */
@OptIn(ExperimentalTestApi::class)
class WorkspaceBackdropTest {
    private var mapClicks = 0
    private var searches = 0
    private var statusBar by mutableStateOf(STATUS_BAR)
    private var available by mutableStateOf(true)

    @Test fun theMapStartsAtTheTopOfAnUprightPhoneBehindTheAppBar() =
        runDesktopComposeUiTest(width = 411, height = 800) {
            showPlaces()
            val map = onNodeWithTag("map").getBoundsInRoot()
            assertEquals(0.dp, map.top)
            assertEquals(411.dp, map.width)
            assertTrue(
                onNodeWithTag("mapControl", useUnmergedTree = true).getBoundsInRoot().top >=
                    onNodeWithTag("workspace_search").getBoundsInRoot().bottom,
            )

            onNodeWithTag("workspace_search").performClick()
            assertEquals(1, searches, "The app bar stays above the map")
            assertEquals(0, mapClicks)
        }

    @Test fun onASidewaysPhoneThePlacesAreInAPanelOverTheMap() =
        runDesktopComposeUiTest(width = 891, height = 411) {
            showPlaces()
            val map = onNodeWithTag("map").getBoundsInRoot()
            assertEquals(0.dp, map.top)
            assertEquals(891.dp, map.width)
            val places = onNodeWithTag("places").getBoundsInRoot()
            assertTrue(places.left > map.width / 2)
            assertTrue(places.right < map.right, "The map shows beside the panel")
            assertTrue(onNodeWithTag("mapControl", useUnmergedTree = true).getBoundsInRoot().right <= places.left)

            // Between the panel and the edge of the screen there is only map.
            onRoot().performTouchInput { click(Offset(886f, 250f)) }
            assertEquals(1, mapClicks)
        }

    @Test fun aTabletKeepsTheMapInAPanelBelowTheAppBar() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            showPlaces()
            val search = onNodeWithTag("workspace_search").getBoundsInRoot()
            assertTrue(onNodeWithTag("map").getBoundsInRoot().top >= search.bottom)
        }

    @Test fun withoutAMapThePlacesFillTheRoomBelowTheAppBar() =
        runDesktopComposeUiTest(width = 411, height = 800) {
            available = false
            showPlaces()
            val search = onNodeWithTag("workspace_search").getBoundsInRoot()
            val places = onNodeWithTag("places").getBoundsInRoot()
            assertTrue(places.top >= search.bottom)
            assertTrue(places.height > 400.dp)
        }

    @Test fun aLinkToPlacesPutsTheMapBehindTheAppBarAndKeepsItsControlsBelow() =
        runDesktopComposeUiTest(width = 411, height = 800) {
            showPlacesFromLink()
            val map = onNodeWithTag("map").getBoundsInRoot()
            assertEquals(0.dp, map.top)
            assertEquals(800.dp, map.bottom)
            val search = onNodeWithTag("workspace_search").getBoundsInRoot()
            assertTrue(search.top >= STATUS_BAR.dp)
            assertTrue(onNodeWithTag("mapControl", useUnmergedTree = true).getBoundsInRoot().top >= search.bottom)
        }

    @Test fun aStatusBarThatArrivesLaterStillLeavesTheMapAtTheTopOfTheScreen() =
        runDesktopComposeUiTest(width = 411, height = 800) {
            statusBar = 0
            showPlacesFromLink()
            runOnIdle { statusBar = STATUS_BAR }
            waitForIdle()
            assertEquals(0.dp, onNodeWithTag("map").getBoundsInRoot().top)
            val search = onNodeWithTag("workspace_search").getBoundsInRoot()
            assertTrue(search.top >= STATUS_BAR.dp)
            assertTrue(onNodeWithTag("mapControl", useUnmergedTree = true).getBoundsInRoot().top >= search.bottom)
        }

    @Test fun aLinkToPlacesOnATabletKeepsTheMapInAPanelBelowTheAppBar() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            showPlacesFromLink()
            val search = onNodeWithTag("workspace_search").getBoundsInRoot()
            val map = onNodeWithTag("map").getBoundsInRoot()
            assertTrue(map.top >= search.bottom)
            assertTrue(map.bottom <= (800 - GESTURE_BAR).dp)
        }

    private fun ComposeUiTest.showPlacesFromLink() {
        setContent {
            LogDateTheme {
                WithPhoneSystemBars(statusBar) {
                    CompositionLocalProvider(LocalWorkspaceSearchAction provides { searches++ }) {
                        WorkspaceRouteFrame(composePanels = false) { Places() }
                    }
                }
            }
        }
        onNodeWithText("Mothership Coffee").fetchSemanticsNode()
    }

    private fun ComposeUiTest.showPlaces() {
        setContent {
            LogDateTheme {
                WorkspaceScaffold(
                    listOf(
                        WorkspaceDestination("places", "Places", Icons.Default.Place),
                        WorkspaceDestination("journals", "Journals", Icons.Default.Place),
                    ),
                    "places",
                    {},
                    onSearch = { searches++ },
                ) {
                    Places()
                }
            }
        }
        onNodeWithText("Mothership Coffee").fetchSemanticsNode()
    }

    @Suppress("ktlint:standard:function-naming")
    @Composable
    private fun Places() {
        WorkspaceSupportingSheet(
            "Six places",
            focusAvailable = available,
            initialExtent = SupportingExtent.Browsing,
            supportingContainment = PanelContainment.Collection,
            header = { Text("Your places") },
            focus = {
                Box(Modifier.fillMaxSize().testTag("map").clickable { mapClicks++ }) {
                    Box(Modifier.fillMaxSize().clearOfSupportingOverlap().testTag("mapControl"))
                }
            },
            supporting = { Box(Modifier.fillMaxSize().testTag("places")) { Text("Mothership Coffee") } },
        )
    }
}
