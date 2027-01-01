package app.logdate.feature.location.timeline.ui.history

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import app.logdate.client.text.toUiText
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertTrue

/** Nothing on the map covers anything else on it. */
@OptIn(ExperimentalTestApi::class)
class HistoryMapOverlayTest {
    @Test fun theSlowMapMessageStaysBesideTheControls() = verify(fontScale = 1f)

    @Test fun theSlowMapMessageStaysBesideTheControlsWithLargeText() = verify(fontScale = 2f)

    private fun verify(fontScale: Float) =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                    LogDateTheme {
                        HistoryMapOverlay(
                            slow = true,
                            selected =
                                HistoryMapMarker(
                                    "lake",
                                    HistoryCoordinate(47.6, -122.3),
                                    "Green Lake Park and boathouse".toUiText(),
                                ),
                            showsControls = true,
                            useHybridMap = false,
                            onFitDay = {},
                            onToggleMapType = {},
                        )
                    }
                }
            }
            val message = onNodeWithText("Map is taking longer to load").getBoundsInRoot()
            val place = onNodeWithText("Green Lake Park and boathouse").getBoundsInRoot()
            val controls = onNodeWithContentDescription("Fit day on map").getBoundsInRoot()
            assertTrue(message.right <= controls.left)
            assertTrue(place.right <= controls.left)
            assertTrue(message.bottom <= place.top)
        }
}
