@file:OptIn(ExperimentalTestApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.client.location.settings.LocationCaptureMode
import app.logdate.client.location.settings.LocationTrackingSettings
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldablePosture
import app.logdate.ui.foldable.provideFoldableLayoutInfo
import app.logdate.ui.theme.LogDateTheme
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/** Renders Wave 3 standardized Core Settings screens headlessly for visual verification. */
class Wave3SettingsRenderTest {
    private val outputDir =
        System.getenv("LOGDATE_WAVE3_SCREENSHOT_DIR")?.let(::File)
            ?: File("build/reports/wave3-screenshots")

    private val enabledLocation =
        LocationTrackingSettings(
            backgroundTrackingEnabled = true,
            captureMode = LocationCaptureMode.PASSIVE,
        )

    @Test
    fun `renders location phone and book posture`() {
        val phone =
            capture(411, 891, assert = { onNodeWithText("View Places").assertExists() }) {
                LocationSettingsContent(
                    settings = enabledLocation,
                    onBack = {},
                    onToggleBackgroundTracking = {},
                    onSetCaptureMode = {},
                    onShowLocationTimeline = {},
                    onNavigateToTrackingOptions = {},
                    onNavigateToInterval = {},
                )
            }
        writePng(phone, "wave3-location-phone")

        val bookPosture =
            FoldableLayoutInfo(
                isFoldable = true,
                posture = FoldablePosture.Book,
                hinge =
                    FoldableHingeInfo(
                        orientation = FoldableHingeOrientation.Vertical,
                        state = FoldableHingeState.HalfOpened,
                        occlusionType = FoldableOcclusionType.Full,
                        bounds = FoldableHingeBounds(490.dp, 0.dp, 510.dp, 760.dp, 20.dp, 760.dp),
                        isSeparating = true,
                    ),
            )
        val book =
            capture(1000, 760, assert = { onNodeWithContentDescription("Back").assertExists() }) {
                provideFoldableLayoutInfo(bookPosture) {
                    LocationSettingsContent(
                        settings = enabledLocation,
                        onBack = {},
                        onToggleBackgroundTracking = {},
                        onSetCaptureMode = {},
                        onShowLocationTimeline = {},
                        onNavigateToTrackingOptions = {},
                        onNavigateToInterval = {},
                    )
                }
            }
        writePng(book, "wave3-location-book")
    }

    @Test
    fun `renders voice notes phone`() {
        val image =
            capture(411, 891, assert = { onNodeWithContentDescription("Back").assertExists() }) {
                AudioNotesSettingsContent(
                    state =
                        VoiceNotesSettingsViewModel.UiState(
                            transcription = VoiceNotesSettingsViewModel.ModelRowState(ModelDownloadStatus.Completed),
                            tagging = VoiceNotesSettingsViewModel.ModelRowState(ModelDownloadStatus.Idle),
                            supportsLiveTranscription = true,
                            quietSaveAvailable = true,
                            quietSaveEnabled = true,
                        ),
                    onOpenTranscription = {},
                    onOpenSoundRecognition = {},
                    onBack = {},
                )
            }
        writePng(image, "wave3-voicenotes-phone")
    }

    private fun capture(
        width: Int,
        height: Int,
        assert: androidx.compose.ui.test.DesktopComposeUiTest.() -> Unit = {},
        content: @Composable () -> Unit,
    ): BufferedImage {
        lateinit var result: BufferedImage
        runDesktopComposeUiTest(width = width, height = height) {
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) { content() }
            }
            mainClock.advanceTimeBy(1_000)
            waitForIdle()
            assert()
            result = onRoot().captureToImage().toBufferedImage()
        }
        return result
    }

    private fun ImageBitmap.toBufferedImage(): BufferedImage {
        val pixels = toPixelMap()
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, pixels[x, y].toArgb())
        return image
    }

    private fun writePng(
        image: BufferedImage,
        name: String,
    ) {
        outputDir.mkdirs()
        ImageIO.write(image, "png", File(outputDir, "$name.png"))
    }
}
