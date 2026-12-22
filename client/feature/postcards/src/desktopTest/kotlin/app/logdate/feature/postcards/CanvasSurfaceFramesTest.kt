package app.logdate.feature.postcards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.ui.CanvasSurface
import app.logdate.feature.postcards.ui.CanvasViewportState
import app.logdate.feature.postcards.ui.ViewportPosition
import app.logdate.feature.postcards.ui.rememberCanvasImages
import app.logdate.feature.postcards.ui.rememberCanvasPainter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Looks at every frame drawn, because a canvas at the wrong size for one frame shows as a flash. */
@OptIn(ExperimentalTestApi::class)
class CanvasSurfaceFramesTest {
    @Test
    fun `a canvas is the right size from its first frame and right after the window changes size`() =
        runDesktopComposeUiTest(width = 900, height = 700) {
            val viewport = CanvasViewportState()
            val drawn = mutableListOf<ViewportPosition>()
            var width by mutableStateOf(400.dp)
            setContent {
                Box(Modifier.size(width, 600.dp)) {
                    CanvasSurface(
                        document = postcard,
                        slide = 0,
                        painter = rememberCanvasPainter(),
                        images = rememberCanvasImages(postcard, emptyMap()),
                        viewport = viewport,
                        slidesInView = 1,
                        onSlideChange = {},
                        modifier =
                            Modifier.drawWithContent {
                                drawn += ViewportPosition(viewport.scale, viewport.offset)
                                drawContent()
                            },
                    )
                }
            }
            waitForIdle()
            val opened = ViewportPosition(viewport.scale, viewport.offset)
            assertEquals(listOf(opened), drawn.distinct())

            width = 800.dp
            waitForIdle()
            assertEquals(listOf(opened, ViewportPosition(viewport.scale, viewport.offset)), drawn.distinct())
        }

    private val postcard =
        PostcardDocument(
            id = Uuid.random(),
            title = "",
            createdAt = Instant.parse("2026-06-14T18:00:00Z"),
            modifiedAt = Instant.parse("2026-06-14T18:00:00Z"),
            background = CanvasBackground.SolidColor("#FFF5E6"),
        )
}
