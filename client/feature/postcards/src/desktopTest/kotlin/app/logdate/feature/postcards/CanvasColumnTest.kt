package app.logdate.feature.postcards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import app.logdate.feature.postcards.ui.CanvasColumn
import app.logdate.feature.postcards.ui.SlideStripHeights
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class CanvasColumnTest {
    @Test
    fun `a tall phone gives its spare height to the strip and shares out the rest`() =
        runComposeUiTest {
            show(height = 780.dp, canvasHeight = { 480.dp })

            assertEquals(SlideStripHeights.endInclusive, bounds("strip").height)
            val underStrip = bounds("tools").top - bounds("strip").bottom
            val besideSlide = (bounds("canvas").height - 480.dp) / 2
            assertTrue(abs((underStrip - besideSlide).value) <= 8.5f, "$underStrip under the strip, $besideSlide beside the slide")
        }

    @Test
    fun `a wide window keeps the strip small and gives the height to the slides`() =
        runComposeUiTest {
            show(height = 600.dp, canvasHeight = { 1000.dp })

            assertEquals(SlideStripHeights.start, bounds("strip").height)
            assertEquals(600.dp - 72.dp - SlideStripHeights.start - 8.dp, bounds("canvas").height)
        }

    @Test
    fun `without a strip the canvas reaches the tools`() =
        runComposeUiTest {
            show(height = 780.dp, canvasHeight = { 480.dp }, hasStrip = false)

            assertEquals(bounds("tools").top, bounds("canvas").bottom)
        }

    @Test
    fun `without a canvas the strip is in the middle and the tools are at the bottom`() =
        runComposeUiTest {
            show(height = 400.dp, canvasHeight = null)

            assertEquals(400.dp, bounds("tools").bottom)
            assertEquals(bounds("strip").top, bounds("tools").top - bounds("strip").bottom)
        }

    private fun ComposeUiTest.bounds(tag: String): DpRect = onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private fun ComposeUiTest.show(
        height: Dp,
        canvasHeight: ((Dp) -> Dp)?,
        hasStrip: Boolean = true,
    ) = setContent {
        CanvasColumn(
            canvasHeight = canvasHeight,
            canvas = { if (canvasHeight != null) Box(Modifier.fillMaxSize().testTag("canvas")) },
            strip = { if (hasStrip) Box(Modifier.fillMaxWidth().height(SlideStripHeights.endInclusive).testTag("strip")) },
            tools = { Box(Modifier.fillMaxWidth().height(72.dp).testTag("tools")) },
            modifier = Modifier.size(400.dp, height),
        )
    }
}
