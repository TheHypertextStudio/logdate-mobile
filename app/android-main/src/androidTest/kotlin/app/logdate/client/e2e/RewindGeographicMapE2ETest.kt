@file:Suppress("ktlint:standard:function-naming")

package app.logdate.client.e2e

import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.logdate.client.text.toUiText
import app.logdate.feature.rewind.ui.LocationMapRewindPanelUiState
import app.logdate.feature.rewind.ui.MapPanelPoint
import app.logdate.feature.rewind.ui.SubtitledRewindPanelUiState
import app.logdate.feature.rewind.ui.detail.RewindStoryContent
import app.logdate.feature.rewind.ui.detail.RewindStoryView
import app.logdate.ui.maps.LocalGoogleMapsAvailabilityOverride
import app.logdate.ui.platform.LocalReduceMotionOverride
import app.logdate.ui.theme.LogDateTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Synthetic coordinates only. Run on an emulator or Gradle Managed Device. */
class RewindGeographicMapE2ETest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before fun configureSystemBars() {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
    }

    @Test fun geographyLoadsBehindMarkersAndMapTapsStillAdvanceTheStory() {
        showMap(listOf(MapPanelPoint(36.1699, -115.1398), MapPanelPoint(36.1716, -115.1460), MapPanelPoint(36.1740, -115.1320)))
        awaitMap()
        assertCardStandsInsideTheStage()
        capture("rewind-geographic-map")
        compose.onNodeWithTag("rewind-native-map").performTouchInput { click(Offset(width * 0.75f, height * 0.5f)) }
        compose.onNodeWithText("Next moment").assertIsDisplayed()
    }

    @Test fun boundedSceneKeepsItsCardInsideWithoutAdoptingWindowInsets() {
        showMap(listOf(MapPanelPoint(36.1699, -115.1398)), bounded = true)
        awaitMap()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val scene = compose.onNodeWithTag("rewind-story-focus").fetchSemanticsNode().boundsInRoot
        assertTrue("Responsive parent can bound the scene", scene.height < root.height && scene.width < root.width)
        assertCardStandsInsideTheStage()
        val card = compose.onNodeWithTag("rewind-map-surface").fetchSemanticsNode().boundsInRoot
        val heading = compose.onNodeWithText("Where your week was").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "A card must not inherit the window's top inset",
            heading.top - card.top <= with(compose.density) { 96.dp.toPx() } + 1f,
        )
        capture("rewind-bounded-scene-map")
    }

    @Test fun single1() = singleLocationRendersOneRealNeighborhood()

    @Test fun single2() = singleLocationRendersOneRealNeighborhood()

    @Test fun single3() = singleLocationRendersOneRealNeighborhood()

    @Test fun single4() = singleLocationRendersOneRealNeighborhood()

    @Test fun single5() = singleLocationRendersOneRealNeighborhood()

    @Test fun single6() = singleLocationRendersOneRealNeighborhood()

    @Test fun single7() = singleLocationRendersOneRealNeighborhood()

    @Test fun single8() = singleLocationRendersOneRealNeighborhood()

    @Test fun single9() = singleLocationRendersOneRealNeighborhood()

    @Test fun single10() = singleLocationRendersOneRealNeighborhood()

    @Test fun single11() = singleLocationRendersOneRealNeighborhood()

    @Test fun single12() = singleLocationRendersOneRealNeighborhood()

    @Test fun single13() = singleLocationRendersOneRealNeighborhood()

    @Test fun single14() = singleLocationRendersOneRealNeighborhood()

    @Test fun single15() = singleLocationRendersOneRealNeighborhood()

    @Test fun single16() = singleLocationRendersOneRealNeighborhood()

    @Test fun single17() = singleLocationRendersOneRealNeighborhood()

    @Test fun single18() = singleLocationRendersOneRealNeighborhood()

    @Test fun single19() = singleLocationRendersOneRealNeighborhood()

    @Test fun single20() = singleLocationRendersOneRealNeighborhood()

    @Test fun single21() = singleLocationRendersOneRealNeighborhood()

    @Test fun single22() = singleLocationRendersOneRealNeighborhood()

    @Test fun single23() = singleLocationRendersOneRealNeighborhood()

    @Test fun single24() = singleLocationRendersOneRealNeighborhood()

    @Test fun single25() = singleLocationRendersOneRealNeighborhood()

    @Test fun single26() = singleLocationRendersOneRealNeighborhood()

    @Test fun single27() = singleLocationRendersOneRealNeighborhood()

    @Test fun single28() = singleLocationRendersOneRealNeighborhood()

    @Test fun single29() = singleLocationRendersOneRealNeighborhood()

    @Test fun single30() = singleLocationRendersOneRealNeighborhood()

    @Test fun single31() = singleLocationRendersOneRealNeighborhood()

    @Test fun single32() = singleLocationRendersOneRealNeighborhood()

    @Test fun single33() = singleLocationRendersOneRealNeighborhood()

    @Test fun single34() = singleLocationRendersOneRealNeighborhood()

    @Test fun single35() = singleLocationRendersOneRealNeighborhood()

    @Test fun single36() = singleLocationRendersOneRealNeighborhood()

    @Test fun single37() = singleLocationRendersOneRealNeighborhood()

    @Test fun single38() = singleLocationRendersOneRealNeighborhood()

    @Test fun single39() = singleLocationRendersOneRealNeighborhood()

    @Test fun single40() = singleLocationRendersOneRealNeighborhood()

    @Test fun singleLocationRendersOneRealNeighborhood() {
        showMap(listOf(MapPanelPoint(36.1699, -115.1398)))
        awaitMap()
        capture("rewind-single-location-map")
    }

    @Test fun reducedMotionKeepsTheImmersiveMapAndStoryNavigation() {
        showMap(OUTLIER_POINTS, reduceMotion = true, fontScale = 2f)
        awaitMap()
        capture("rewind-immersive-map-reduced-motion-large-text")
        compose.onNodeWithTag("rewind-native-map").performTouchInput { click(Offset(width * 0.75f, height * 0.65f)) }
        compose.onNodeWithText("Next moment").assertIsDisplayed()
    }

    @Test fun distantLocationsKeepTheOutlierNoticeAndAttributionVisible() {
        showMap(OUTLIER_POINTS)
        awaitMap()
        compose.onNodeWithTag("rewind-map-notice").assertIsDisplayed()
        capture("rewind-immersive-map-outlier")
    }

    @Test fun mapSwipesNavigateTheStoryInsteadOfPanning() {
        showMap(listOf(MapPanelPoint(36.1699, -115.1398)))
        awaitMap()
        compose.onNodeWithTag("rewind-native-map").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Next moment").assertIsDisplayed()
    }

    @Test fun missingConfigurationShowsAnHonestUnavailableState() {
        showMap(listOf(MapPanelPoint(36.1699, -115.1398)), mapsEnabled = false)
        compose.onNodeWithText("Map unavailable on this device.").assertIsDisplayed()
        capture("rewind-map-unavailable")
    }

    @Test fun emptyLocationsDoNotDrawFakeGeography() {
        showMap(emptyList())
        compose.onNodeWithText("No locations to show on this map.").assertIsDisplayed()
    }

    private companion object {
        val OUTLIER_POINTS =
            listOf(
                MapPanelPoint(36.1699, -115.1398),
                MapPanelPoint(36.1716, -115.1460),
                MapPanelPoint(36.1740, -115.1320),
                MapPanelPoint(-33.86, 151.21),
            )
    }

    private fun showMap(
        points: List<MapPanelPoint>,
        mapsEnabled: Boolean? = null,
        reduceMotion: Boolean? = null,
        fontScale: Float? = null,
        bounded: Boolean = false,
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalGoogleMapsAvailabilityOverride provides mapsEnabled,
                LocalReduceMotionOverride provides reduceMotion,
                LocalDensity provides Density(density.density, fontScale ?: density.fontScale),
            ) {
                LogDateTheme {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        RewindStoryView(
                            panels =
                                listOf(
                                    LocationMapRewindPanelUiState(
                                        points,
                                        "Where your week was".toUiText(),
                                        "Your recorded locations".toUiText(),
                                    ),
                                    SubtitledRewindPanelUiState("Next moment", "Tuesday".toUiText()),
                                ),
                            onExit = {},
                            externalPause = true,
                            modifier = if (bounded) Modifier.size(320.dp, 500.dp) else Modifier.fillMaxSize(),
                        ) { RewindStoryContent(it) }
                    }
                }
            }
        }
    }

    private fun awaitMap() {
        compose.waitUntil(60_000) {
            compose
                .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Map loaded"))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        val (card, map) = boundsOf("rewind-map-surface", "rewind-native-map")
        assertFalse("The map must be on screen", map.isEmpty)
        assertEquals("Geography must fill its card behind its overlay text", card, map)
    }

    /**
     * Where the elements with these [tags] are, all read between two frames. Read from the test's own thread,
     * a position can come from a layout that is still being placed, because the native map lays out after
     * Compose is idle.
     */
    private fun boundsOf(vararg tags: String): List<Rect> {
        val nodes = tags.map { compose.onNodeWithTag(it).fetchSemanticsNode() }
        return compose.runOnUiThread { nodes.map { it.boundsInRoot } }
    }

    private fun assertCardStandsInsideTheStage() {
        val (stage, card) = boundsOf("rewind-story-focus", "rewind-map-surface")
        assertTrue(
            "The map card $card must leave the stage $stage visible on every side",
            card.left > stage.left && card.top > stage.top && card.right < stage.right && card.bottom < stage.bottom,
        )
        assertEquals("The map card must be centered on the stage", stage.center.x, card.center.x, 1f)
    }

    private fun capture(name: String) {
        val directory =
            InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
                ?: error("Map screenshots require an explicit emulator output directory")
        val file = File(directory, "$name.png")
        file.parentFile?.mkdirs()
        compose.waitForIdle()
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.waitForIdle()
        val map =
            compose
                .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Map loaded"))
                .fetchSemanticsNodes()
                .firstOrNull()
        compose.waitUntil(10_000) {
            if (!device.takeScreenshot(file)) return@waitUntil false
            if (map == null) return@waitUntil true
            val bounds = map.boundsInWindow
            val image = BitmapFactory.decodeFile(file.absolutePath) ?: return@waitUntil false
            // Reject captures taken before the fade has delivered geography.
            val samples = listOf(0.15f to 0.55f, 0.85f to 0.55f, 0.15f to 0.75f, 0.85f to 0.75f)
            val visible =
                samples.count { (x, y) ->
                    val pixel = image.getPixel((bounds.left + bounds.width * x).toInt(), (bounds.top + bounds.height * y).toInt())
                    android.graphics.Color.red(pixel) > 25 &&
                        android.graphics.Color.green(pixel) > 30 &&
                        android.graphics.Color.blue(pixel) > 35
                }
            image.recycle()
            visible >= 2
        }
    }
}
