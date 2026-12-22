package app.logdate.feature.postcards

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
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

/** Drags on the canvas of the real editor and counts the ticks that are felt. */
@OptIn(ExperimentalTestApi::class)
class CanvasEditorInteractionTest {
    private val haptics = CountingHaptics()
    private val photos = List(6) { MemoryPhoto("file:///missing/$it.jpg", Uuid.random(), aspectRatio = 1f) }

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
        check: ComposeUiTest.(CanvasEditorViewModel) -> Unit,
    ) = runDesktopComposeUiTest(width = 400, height = 860) {
        val editor =
            CanvasEditorViewModel(
                target = PostcardEditorTarget(postcardId = Uuid.random(), start = start),
                postcardRepository = FakePostcardRepository(),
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
