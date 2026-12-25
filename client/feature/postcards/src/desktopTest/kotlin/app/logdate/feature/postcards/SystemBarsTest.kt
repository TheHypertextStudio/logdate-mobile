@file:OptIn(ExperimentalTestApi::class)

package app.logdate.feature.postcards

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.ui.CanvasShareContent
import app.logdate.feature.postcards.ui.CanvasShareState
import app.logdate.feature.postcards.ui.rememberCanvasImages
import app.logdate.feature.postcards.ui.rememberCanvasPainter
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The share screen's controls stay clear of the camera, the status bar and the gesture bar on every kind of window. */
class SystemBarsTest {
    @Test fun phone() = staysClear(411, 891)

    @Test fun smallPhone() = staysClear(360, 640)

    @Test fun landscapePhone() = staysClear(891, 411)

    @Test fun smallLandscapePhone() = staysClear(640, 360)

    @Test fun landscapePhoneWithTheCameraOnTheRight() = staysClear(800, 360, SystemBars(24.dp, 24.dp, right = 48.dp))

    @Test fun landscapePhoneWithButtonNavigation() = staysClear(800, 360, SystemBars(24.dp, left = 32.dp, right = 48.dp))

    @Test fun openFoldable() = staysClear(840, 960)

    @Test fun tablet() = staysClear(1280, 800)

    private fun staysClear(
        width: Int,
        height: Int,
        bars: SystemBars = SystemBars.on(width, height),
    ) = runDesktopComposeUiTest(width = width, height = height) {
        setContent {
            LogDateTheme {
                WithSystemBars(bars) {
                    CanvasShareContent(
                        document = card,
                        state = CanvasShareState(imageUris = listOf("file:card.jpg")),
                        painter = rememberCanvasPainter(),
                        images = rememberCanvasImages(card, emptyMap()),
                        onBack = {},
                        onCaption = {},
                        onShare = {},
                        onSave = {},
                        onRetry = {},
                        onPrint = {},
                    )
                }
            }
        }
        waitForIdle()

        val clear = DpRect(bars.left, bars.top, width.dp - bars.right, height.dp - bars.bottom)
        val buttons = listOf("Share", "Save to photos", "Mail a postcard").map { onNodeWithText(it) }
        (buttons + onNodeWithContentDescription("Back")).forEach { it.assertInside(clear) }
        assertEquals(1, buttons.map { it.getUnclippedBoundsInRoot().height() }.distinct().size, "The buttons differ in height")
    }

    private fun DpRect.height() = bottom - top

    private fun SemanticsNodeInteraction.assertInside(clear: DpRect) {
        val bounds = getUnclippedBoundsInRoot()
        val isInside =
            bounds.left >= clear.left && bounds.top >= clear.top && bounds.right <= clear.right && bounds.bottom <= clear.bottom
        assertTrue(isInside && bounds.width > 0.dp, "$bounds is not inside $clear")
    }

    private companion object {
        val card =
            PostcardDocument(
                id = Uuid.random(),
                title = "",
                createdAt = Instant.parse("2026-06-14T12:00:00Z"),
                modifiedAt = Instant.parse("2026-06-14T12:00:00Z"),
                frame = CanvasFrame(format = CanvasFormat.POSTCARD, size = CanvasSize.PORTRAIT, slideCount = 1),
            )
    }
}
