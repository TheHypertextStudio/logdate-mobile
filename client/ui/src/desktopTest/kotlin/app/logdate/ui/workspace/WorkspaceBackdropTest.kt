package app.logdate.ui.workspace

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Text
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
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** On phones a map fills the screen behind the app bar, with the list of places over it. */
@OptIn(ExperimentalTestApi::class)
class WorkspaceBackdropTest {
    private var mapClicks = 0
    private var searches = 0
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
        }
        onNodeWithText("Mothership Coffee").fetchSemanticsNode()
    }
}
