package app.logdate.feature.postcards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import app.logdate.feature.postcards.ui.CoveredCanvas
import app.logdate.feature.postcards.ui.FloatingControls
import app.logdate.feature.postcards.ui.FloatingLayout
import app.logdate.feature.postcards.ui.LocalCoveredSides
import app.logdate.feature.postcards.ui.SlideStripHeights
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class FloatingLayoutTest {
    private val covered = CoveredCanvas()
    private val padding get() = covered.goal

    @Test
    fun `the canvas fills the window under its controls`() =
        runComposeUiTest {
            show(height = 740.dp, canvasHeight = { 440.dp })

            assertEquals(DpRect(0.dp, 0.dp, 400.dp, 740.dp), bounds("canvas"))
        }

    @Test
    fun `a tall phone gives its spare height to the strip and shares out the rest`() =
        runComposeUiTest {
            show(height = 740.dp, canvasHeight = { 440.dp })

            assertEquals(SlideStripHeights.endInclusive, bounds("strip").height)
            val underStrip = bounds("tools").top - bounds("strip").bottom
            val besideSlide = (bounds("strip").top - 440.dp) / 2
            assertTrue(abs((underStrip - besideSlide).value) <= 8.5f, "$underStrip under the strip, $besideSlide beside the slide")
        }

    @Test
    fun `a wide window keeps the strip small and gives the height to the slides`() =
        runComposeUiTest {
            show(height = 600.dp, canvasHeight = { 1000.dp })

            assertEquals(SlideStripHeights.start, bounds("strip").height)
            assertEquals(600.dp - 72.dp - 16.dp - SlideStripHeights.start - 8.dp, bounds("strip").top)
        }

    @Test
    fun `slides fit between the controls`() =
        runComposeUiTest {
            show(height = 740.dp, canvasHeight = { 440.dp })

            assertEquals(with(density) { (740.dp - bounds("strip").top).toPx() }, padding.bottom, 1f)
            assertEquals(0f, padding.left)
        }

    @Test
    fun `controls at the side stand clear of the edge and cover only that side`() =
        runComposeUiTest {
            show(height = 360.dp, canvasHeight = { 1000.dp }, hasStrip = false, hasSide = true)

            assertEquals(24.dp, bounds("side").left)
            assertEquals(with(density) { 88.dp.toPx() }, padding.left, 1f)
            assertEquals(0f, padding.bottom)
        }

    @Test
    fun `slides and the strip run on under a panel`() =
        runComposeUiTest {
            show(height = 740.dp, canvasHeight = { 440.dp }, hasPanel = true)

            assertEquals(DpRect(0.dp, 0.dp, 400.dp, 740.dp), bounds("canvas"))
            assertEquals(400.dp, bounds("strip").right)
            assertEquals(bounds("panel").left, bounds("in strip").right)
            assertEquals(with(density) { (400.dp - bounds("panel").left).toPx() }, padding.right, 1f)
        }

    @Test
    fun `without a canvas the strip is in the middle and the tools are at the bottom`() =
        runComposeUiTest {
            show(height = 400.dp, canvasHeight = null)

            assertEquals(400.dp - 16.dp, bounds("tools").bottom)
            assertEquals(bounds("strip").top.value, (bounds("tools").top - bounds("strip").bottom).value, 1f)
        }

    private fun ComposeUiTest.bounds(tag: String): DpRect = onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private fun ComposeUiTest.show(
        height: Dp,
        canvasHeight: ((Dp) -> Dp)?,
        hasStrip: Boolean = true,
        hasSide: Boolean = false,
        hasPanel: Boolean = false,
    ) = setContent {
        FloatingLayout(
            canvasHeight = canvasHeight,
            canvas = { Box(Modifier.testTag("canvas")) },
            controls =
                FloatingControls(
                    start = { if (hasSide) Box(Modifier.width(64.dp).fillMaxHeight().testTag("side")) },
                    end = { if (hasPanel) Box(Modifier.width(200.dp).fillMaxHeight().testTag("panel")) },
                    strip = {
                        if (hasStrip) {
                            Box(Modifier.fillMaxWidth().height(SlideStripHeights.endInclusive).testTag("strip")) {
                                Box(Modifier.fillMaxSize().padding(LocalCoveredSides.current).testTag("in strip"))
                            }
                        }
                    },
                    bottom = { if (!hasSide) Box(Modifier.fillMaxWidth().height(72.dp).testTag("tools")) },
                ),
            covered = covered,
            modifier = Modifier.size(400.dp, height),
        )
    }
}
