package app.logdate.feature.postcards

import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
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
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A finished postcard can be printed and mailed from where it is shared. */
@OptIn(ExperimentalTestApi::class)
class CanvasSharePrintTest {
    private var printed: String? = null
    private val onPrint: (String) -> Unit = { printed = it }
    private var shared: String? = null
    private var kept: String? = null

    @Test
    fun aPostcardIsPrintedFromTheImageItBecame() =
        share(postcard, images = listOf("file:card.jpg"), onPrint) {
            onNodeWithText(PRINT).performClick()
            assertEquals("file:card.jpg", printed)
        }

    @Test
    fun printingWaitsForTheImage() =
        share(postcard, images = null, onPrint) {
            onNodeWithText(PRINT).assertIsNotEnabled()
        }

    @Test
    fun aCarouselIsNotOfferedAsACard() =
        share(postcard.copy(frame = carousel), images = listOf("file:1.jpg", "file:2.jpg", "file:3.jpg"), onPrint) {
            onNodeWithText(PRINT).assertDoesNotExist()
        }

    @Test
    fun printingIsNotOfferedWhileItIsOff() =
        share(postcard, images = listOf("file:card.jpg"), onPrint = null) {
            onNodeWithText(PRINT).assertDoesNotExist()
        }

    @Test
    fun theCaptionIsSharedAndKept() =
        share(postcard, images = listOf("file:card.jpg"), onPrint = null) {
            onNodeWithText("Caption").performTextInput("Mirror Lake")
            onNodeWithText("Share").performClick()
            assertEquals("Mirror Lake", shared)

            mainClock.advanceTimeBy(1_000)
            waitForIdle()
            assertEquals("Mirror Lake", kept)
        }

    private fun share(
        document: PostcardDocument,
        images: List<String>?,
        onPrint: ((String) -> Unit)?,
        check: DesktopComposeUiTest.() -> Unit,
    ) = runDesktopComposeUiTest(width = 411, height = 891) {
        setContent {
            LogDateTheme {
                CanvasShareContent(
                    document = document,
                    state = CanvasShareState(imageUris = images),
                    painter = rememberCanvasPainter(),
                    images = rememberCanvasImages(document, emptyMap()),
                    onBack = {},
                    onCaption = { kept = it },
                    onShare = { shared = it },
                    onSave = {},
                    onRetry = {},
                    onPrint = onPrint,
                )
            }
        }
        waitForIdle()
        check()
    }

    private companion object {
        const val PRINT = "Mail a postcard"
        val carousel = CanvasFrame(format = CanvasFormat.CAROUSEL, size = CanvasSize.PORTRAIT, slideCount = 3)
        val postcard =
            PostcardDocument(
                id = Uuid.random(),
                title = "",
                createdAt = Instant.parse("2026-06-14T12:00:00Z"),
                modifiedAt = Instant.parse("2026-06-14T12:00:00Z"),
                frame = CanvasFrame(format = CanvasFormat.POSTCARD, size = CanvasSize.PORTRAIT, slideCount = 1),
            )
    }
}
