package app.logdate.feature.library.ui.detail

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.stickerkit.StickerBaker
import app.logdate.client.stickerkit.di.stickerKitModule
import app.logdate.feature.library.fakes.fakeSticker
import app.logdate.feature.postcards.DesktopCanvasImageFiles
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.koin.dsl.koinApplication
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class OpenStickerTest {
    private val sticker = fakeSticker(Instant.parse("2026-12-14T12:00:00Z"))
    private val photo = Uuid.random()
    private var openedDay: LocalDate? = null
    private var openedPhoto: Uuid? = null
    private var shared: Sticker? = null

    @Test
    fun `its date opens the day it was made`() =
        openSticker {
            onNodeWithText("Ocean Beach", substring = true).performClick()

            assertEquals(LocalDate(2026, 12, 14), openedDay)
        }

    @Test
    fun `it leads to the photo it was cut from`() =
        openSticker {
            onNodeWithText("Open the photo").performClick()

            assertEquals(photo, openedPhoto)
        }

    @Test
    fun `it has no way to a photo that is gone`() = openSticker(source = null) { onNodeWithText("Open the photo").assertDoesNotExist() }

    @Test
    fun `its words sit under it and not on it`() =
        openSticker {
            val picture = onNodeWithContentDescription("Sticker,", substring = true).getBoundsInRoot()
            val words = onNodeWithTag(OpenMediaTags.WORDS).getBoundsInRoot()

            assertTrue(words.top >= picture.bottom, "The words cover the sticker: $words over $picture")
        }

    @Test
    fun `it is shared as a sticker and printed as nothing`() =
        openSticker {
            onNodeWithTag(OpenMediaTags.SHARE).performClick()

            assertEquals(sticker, shared)
            onNodeWithContentDescription("Print postcard").assertDoesNotExist()
        }

    @Test
    fun `its details say when it was made`() =
        openSticker {
            onNodeWithContentDescription("Details").performClick()

            onNodeWithText("Made").assertIsDisplayed()
            onNodeWithText("Sticker").assertIsDisplayed()
        }

    @Test
    fun `it is shared with its white edge and nothing around it`() =
        runTest {
            val artwork = File.createTempFile("artwork", ".png").apply { deleteOnExit() }
            val red = BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB)
            red.createGraphics().apply {
                color = Color.RED
                fillOval(0, 0, 200, 200)
                dispose()
            }
            ImageIO.write(red, "png", artwork)
            val made = fakeSticker(sticker.createdAt, artwork = StickerArtwork(artwork.toURI().toString(), "", 200, 200))
            val koin = koinApplication { modules(stickerKitModule) }.koin

            val address = assertNotNull(StickerFiles(koin.get<StickerBaker>(), DesktopCanvasImageFiles()).write(made))

            val picture = ImageIO.read(File(URI(address)))
            val middle = picture.height / 2
            val row = (0 until picture.width).map { Color(picture.getRGB(it, middle), true) }
            assertEquals(0, row.first().alpha, "Nothing is around it")
            assertTrue(row.any { it.alpha == 255 && it.red > 250 && it.green > 250 && it.blue > 250 }, "It keeps its white edge")
            assertTrue(row[middle].red > 250 && row[middle].green < 5, "Its picture is in the middle")
        }

    private fun openSticker(
        source: StickerSourceItem? = StickerSourceItem(photo, isVideo = false),
        test: ComposeUiTest.() -> Unit,
    ) = runDesktopComposeUiTest(width = 411, height = 891) {
        setContent {
            LogDateTheme {
                MediaDetailContent(
                    state = MediaDetailUiState.StickerContent(sticker, locationDisplayName = "Ocean Beach", source = source),
                    onBack = {},
                    onOpenDay = { openedDay = it },
                    onShare = { error("A sticker has no file of its own to share") },
                    onShareSticker = { shared = it },
                    onOpenStickerSource = { openedPhoto = it },
                    onPrintPhoto = { _, _ -> },
                )
            }
        }
        waitForIdle()
        test()
    }
}
