package app.logdate.feature.postcards

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.repository.postcards.Postcard
import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.feature.postcards.fakes.FakeCanvasGuideSettings
import app.logdate.feature.postcards.fakes.FakeCanvasMemories
import app.logdate.feature.postcards.fakes.FakePostcardRepository
import app.logdate.feature.postcards.fakes.FakeStickerRepository
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.PhotoPaper
import app.logdate.feature.postcards.ui.CanvasEditorContent
import app.logdate.feature.postcards.ui.CanvasEditorViewModel
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import app.logdate.feature.postcards.ui.rememberCanvasPainter
import app.logdate.ui.platform.DefaultLogDateHaptics
import app.logdate.ui.platform.HapticImpactStrength
import app.logdate.ui.platform.HapticNotificationType
import app.logdate.ui.platform.LocalLogDateHaptics
import app.logdate.ui.platform.PlatformHapticsController
import app.logdate.ui.theme.LogDateTheme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** Opens the preview from the real editor, and drags on the real canvas, counting the ticks that are felt. */
@OptIn(ExperimentalTestApi::class)
class CanvasEditorInteractionTest {
    private val haptics = CountingHaptics()
    private val photos = List(6) { MemoryPhoto("file:///missing/$it.jpg", Uuid.random(), aspectRatio = 1f) }

    @Test
    fun `the preview shows only the slides and goes back to the slide it was left on`() =
        editorTest(CanvasStart.Photos(photos.map { it.momentRef.toString() })) { editor ->
            onNodeWithContentDescription("Preview").performClick()
            waitForIdle()
            onNodeWithContentDescription("Change format and size").assertDoesNotExist()
            onNodeWithContentDescription("Slide 1 of", substring = true).assertExists()

            onRoot().performTouchInput { swipeLeft() }
            waitForIdle()
            assertEquals(1, haptics.ticks)

            mainClock.advanceTimeBy(6_000)
            waitForIdle()
            onNodeWithContentDescription("Close").assertDoesNotExist()
            onRoot().performTouchInput { swipeDown() }
            waitForIdle()
            onNodeWithContentDescription("Change format and size").assertExists()
            assertEquals(1, editor.state.value.slide)
        }

    @Test
    fun `the preview works from the keyboard`() =
        editorTest(CanvasStart.Photos(photos.map { it.momentRef.toString() })) { editor ->
            onRoot().performKeyInput { pressKey(Key.P) }
            waitForIdle()
            onNodeWithContentDescription("Close").assertExists()
            onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            waitForIdle()
            assertEquals(1, editor.state.value.slide)

            mainClock.advanceTimeBy(6_000)
            onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
            waitForIdle()
            assertEquals(0, editor.state.value.slide)
            onRoot().performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            onNodeWithContentDescription("Change format and size").assertExists()

            onRoot().performKeyInput { pressKey(Key.P) }
            waitForIdle()
            onNodeWithContentDescription("Close").assertExists()
        }

    @Test
    fun `words still being typed are kept when the preview opens`() =
        editorTest(CanvasStart.Photos(photos.map { it.momentRef.toString() })) { editor ->
            onNodeWithText("Text").performClick()
            waitForIdle()
            onNode(hasContentDescription("Text")).performTextInput("Mirror Lake")
            onNodeWithContentDescription("Preview").performClick()
            waitForIdle()

            onNodeWithContentDescription("Mirror Lake", substring = true).assertExists()
            val document = editor.state.value.document
            assertEquals(1, document.elements.count { it is CanvasElement.Text })
        }

    @Test
    fun `a photo dragged near the middle lands on it with one tick`() =
        editorTest(CanvasStart.Blank) { editor ->
            val middle = placePhotoBesideMiddle(editor)
            val reached = dragPhotoTowards(editor, middle)

            assertTrue(reached)
            assertEquals(1, haptics.ticks)
        }

    @Test
    fun `with snap off a photo goes exactly where it is dragged and nothing ticks`() =
        editorTest(CanvasStart.Blank) { editor ->
            val middle = placePhotoBesideMiddle(editor)
            onNodeWithContentDescription("Change format and size").performClick()
            waitForIdle()
            onNodeWithText("Snap").performClick()
            waitForIdle()
            onNodeWithText("Done").performClick()
            waitForIdle()
            dragPhotoTowards(editor, middle)

            assertEquals(0, haptics.ticks)
        }

    @Test
    fun `a save that fails says what to do and offers another try`() {
        val full =
            object : PostcardRepository by FakePostcardRepository() {
                override suspend fun createPostcard(postcard: Postcard): Unit = error("disk full")
            }
        editorTest(CanvasStart.Blank, full) { editor ->
            editor.addPhoto(photos.first(), 0f, 0f)
            editor.close {}
            waitForIdle()

            onNodeWithText("Not saved. Free up some storage, then try again.").assertExists()
            onNodeWithText("Retry").assertExists()
        }
    }

    /** Puts one photo a little to the side of a slide's middle, away from every line, and returns that middle. */
    private fun ComposeUiTest.placePhotoBesideMiddle(editor: CanvasEditorViewModel): Float {
        editor.setFormat(CanvasFormat.CAROUSEL, null)
        editor.setSize(CanvasSize.PORTRAIT, null)
        waitForIdle()
        val frame = editor.state.value.document.frame
        editor.addPhoto(photos.first(), centerX = frame.width / 2 + 30f, centerY = frame.top + frame.height / 2 + 33f)
        waitForIdle()
        return frame.width / 2
    }

    /** Moves the photo left a pixel at a time and says whether its middle was ever exactly at [middle] for a while. */
    private fun ComposeUiTest.dragPhotoTowards(
        editor: CanvasEditorViewModel,
        middle: Float,
    ): Boolean {
        val photo = onNodeWithContentDescription("Photo", substring = true)
        photo.performTouchInput { down(center) }
        var rests = 0
        repeat(80) {
            photo.performTouchInput { moveBy(Offset(-1f, 0f)) }
            waitForIdle()
            if (abs(editor.photoCenter() - middle) < 0.01f) rests++
        }
        photo.performTouchInput { up() }
        waitForIdle()
        return rests > 3
    }

    private fun CanvasEditorViewModel.photoCenter(): Float {
        val photo =
            state.value.document.elements
                .single() as CanvasElement.Photo
        return photo.transform.x + PhotoPaper.around(photo.width).border + photo.width / 2
    }

    private fun editorTest(
        start: CanvasStart,
        postcards: PostcardRepository = FakePostcardRepository(),
        check: ComposeUiTest.(CanvasEditorViewModel) -> Unit,
    ) = runDesktopComposeUiTest(width = 400, height = 860) {
        val editor =
            CanvasEditorViewModel(
                target = PostcardEditorTarget(postcardId = Uuid.random(), start = start),
                postcardRepository = postcards,
                stickerRepository = FakeStickerRepository(),
                memories = FakeCanvasMemories(photos),
                guideSettings = FakeCanvasGuideSettings(),
            )
        setContent {
            CompositionLocalProvider(LocalLogDateHaptics provides DefaultLogDateHaptics(haptics)) {
                LogDateTheme(dynamicColor = false) {
                    val state by editor.state.collectAsState()
                    CanvasEditorContent(state, editor, rememberCanvasPainter(), onClose = {}, onShare = {}, onOpenDay = null)
                }
            }
        }
        waitForIdle()
        check(editor)
    }

    private class CountingHaptics : PlatformHapticsController {
        var ticks = 0
            private set

        override fun tick() {
            ticks++
        }

        override fun impact(strength: HapticImpactStrength) = Unit

        override fun notification(type: HapticNotificationType) = Unit
    }
}
