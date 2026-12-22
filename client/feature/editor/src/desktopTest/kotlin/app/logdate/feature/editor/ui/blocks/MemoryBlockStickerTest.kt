package app.logdate.feature.editor.ui.blocks

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import app.logdate.feature.editor.ui.camera.CapturedMediaType
import app.logdate.feature.editor.ui.editor.AudioBlockUiState
import app.logdate.feature.editor.ui.editor.CameraBlockUiState
import app.logdate.feature.editor.ui.editor.EntryBlockUiState
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.feature.editor.ui.editor.VideoBlockUiState
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class MemoryBlockStickerTest {
    private fun makeStickerFrom(block: EntryBlockUiState): Pair<String, Uuid?>? {
        var made: Pair<String, Uuid?>? = null
        runSkikoComposeUiTest(size = Size(390f, 780f)) {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    CompositionLocalProvider(LocalEditorMakeSticker provides { uri, noteId -> made = uri to noteId }) {
                        MemoryBlockSurface(block, false, {}, {}, {}) { Text("photo") }
                    }
                }
            }

            onNodeWithTag("block_menu_${block.id}").performClick()
            onNodeWithTag(MAKE_STICKER_MENU_TAG).performClick()
        }
        return made
    }

    @Test
    fun `a chosen photo can become a sticker`() {
        assertEquals("file:///draft.jpg" to null, makeStickerFrom(ImageBlockUiState(uri = "file:///draft.jpg")))
    }

    @Test
    fun `a photo just taken with the camera can become a sticker`() {
        val taken = CameraBlockUiState(uri = "file:///snap.jpg", mediaType = CapturedMediaType.PHOTO)

        assertEquals("file:///snap.jpg" to null, makeStickerFrom(taken))
    }

    @Test
    fun `without a host action the menu has no sticker item`() =
        runSkikoComposeUiTest(size = Size(390f, 780f)) {
            val block = ImageBlockUiState(uri = "file:///draft.jpg")
            setContent {
                LogDateTheme(dynamicColor = false) {
                    MemoryBlockSurface(block, false, {}, {}, {}) { Text("photo") }
                }
            }

            onNodeWithTag("block_menu_${block.id}").performClick()

            onNodeWithText("Edit").assertExists()
            onAllNodesWithTag(MAKE_STICKER_MENU_TAG).assertCountEquals(0)
        }

    @Test
    fun `only photos are sticker sources`() {
        assertNull(stickerSourceUri(VideoBlockUiState(uri = "file:///clip.mp4")))
        assertNull(stickerSourceUri(CameraBlockUiState(uri = "file:///clip.mp4", mediaType = CapturedMediaType.VIDEO)))
        assertNull(stickerSourceUri(AudioBlockUiState()))
        assertNull(stickerSourceUri(TextBlockUiState(content = "words")))
        assertNull(stickerSourceUri(ImageBlockUiState()))
        assertNull(stickerSourceUri(CameraBlockUiState()))
    }
}
