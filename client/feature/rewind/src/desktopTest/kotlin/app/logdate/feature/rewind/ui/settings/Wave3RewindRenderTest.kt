@file:OptIn(ExperimentalTestApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.settings

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.ui.theme.LogDateTheme
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/** Renders the standardized Rewind settings screen headlessly for Wave 3 visual verification. */
class Wave3RewindRenderTest {
    private val outputDir =
        System.getenv("LOGDATE_WAVE3_SCREENSHOT_DIR")?.let(::File)
            ?: File("build/reports/wave3-screenshots")

    @Test
    fun `renders rewind settings phone`() {
        lateinit var result: BufferedImage
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    RewindSettingsContent(
                        autoGenerationEnabled = true,
                        notificationsEnabled = true,
                        reflectionRepliesEnabled = false,
                        onAutoGenerationToggled = {},
                        onNotificationsToggled = {},
                        onReflectionRepliesToggled = {},
                        onBack = {},
                    )
                }
            }
            mainClock.advanceTimeBy(1_000)
            waitForIdle()
            onNodeWithContentDescription("Back").assertExists()
            result = onRoot().captureToImage().toBufferedImage()
        }
        outputDir.mkdirs()
        ImageIO.write(result, "png", File(outputDir, "wave3-rewind-phone.png"))
    }

    private fun ImageBitmap.toBufferedImage(): BufferedImage {
        val pixels = toPixelMap()
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, pixels[x, y].toArgb())
        return image
    }
}
