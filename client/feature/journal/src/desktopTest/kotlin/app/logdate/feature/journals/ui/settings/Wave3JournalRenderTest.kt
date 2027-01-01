@file:OptIn(ExperimentalTestApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.journals.ui.settings

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.shared.model.Journal
import app.logdate.ui.theme.LogDateTheme
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Renders the standardized Journal settings screen headlessly for Wave 3 visual verification. */
class Wave3JournalRenderTest {
    private val outputDir =
        System.getenv("LOGDATE_WAVE3_SCREENSHOT_DIR")?.let(::File)
            ?: File("build/reports/wave3-screenshots")

    @Test
    fun `renders journal settings phone`() {
        val journal =
            Journal(
                id = Uuid.parse("00000000-0000-0000-0000-000000000001"),
                title = "Field Notes",
                description = "Walks, coffee shops, and weekend trips.",
                created = Instant.parse("2026-01-15T12:00:00Z"),
                lastUpdated = Instant.parse("2026-12-20T12:00:00Z"),
            )
        val state =
            JournalSettingsUiState.Loaded(
                journal = journal,
                editedName = journal.title,
                editedDescription = journal.description,
                hasUnsavedChanges = true,
                insights =
                    JournalInsights(
                        entryCount = 42,
                        textCount = 24,
                        imageCount = 12,
                        videoCount = 2,
                        audioCount = 4,
                        oldestEntry = Instant.parse("2026-01-15T12:00:00Z"),
                        newestEntry = Instant.parse("2026-12-20T12:00:00Z"),
                        mostActiveDay = null,
                    ),
            )
        lateinit var result: BufferedImage
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    JournalSettingsScreenContent(
                        uiState = state,
                        onGoBack = {},
                        onShareJournal = {},
                    )
                }
            }
            mainClock.advanceTimeBy(1_000)
            waitForIdle()
            onNodeWithContentDescription("Back").assertExists()
            result = onRoot().captureToImage().toBufferedImage()
        }
        outputDir.mkdirs()
        ImageIO.write(result, "png", File(outputDir, "wave3-journal-phone.png"))
    }

    private fun ImageBitmap.toBufferedImage(): BufferedImage {
        val pixels = toPixelMap()
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, pixels[x, y].toArgb())
        return image
    }
}
