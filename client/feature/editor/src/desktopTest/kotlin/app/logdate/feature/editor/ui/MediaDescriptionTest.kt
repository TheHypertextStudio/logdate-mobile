package app.logdate.feature.editor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.feature.editor.ui.blocks.MemoryBlockSurface
import app.logdate.feature.editor.ui.editor.EntryBlockUiState
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.feature.editor.ui.editor.VideoBlockUiState
import app.logdate.feature.editor.ui.editor.mediaAltText
import app.logdate.feature.editor.ui.image.ImageBlockEditor
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MediaDescriptionTest {
    @Test
    fun `describing a photo makes the picture read those words before its caption`() =
        runDesktopComposeUiTest(width = 500, height = 900) {
            val photo = mutableStateOf(ImageBlockUiState(uri = "sample", caption = "Our campsite"))
            setContent {
                MaterialTheme {
                    ImageBlockEditor(
                        photo.value,
                        onBlockUpdated = { photo.value = it },
                        onDeleteRequested = {},
                        previewImagePainter = ColorPainter(Color.Green),
                    )
                }
            }
            onNodeWithTag("photo_actions").performClick()
            onNodeWithText("Describe this photo").performClick()
            onNodeWithTag("media_description").performTextInput(" A tent between two pines ")
            onNodeWithTag("save_media_description").performClick()

            assertEquals("A tent between two pines", photo.value.altText)
            onNodeWithContentDescription("A tent between two pines. Our campsite").assertExists()
        }

    @Test
    fun `a description that already exists can be changed from the entry page and cancelled`() =
        runDesktopComposeUiTest(width = 500, height = 900) {
            val block = mutableStateOf<EntryBlockUiState>(VideoBlockUiState(uri = "clip.mp4", altText = "Waves"))
            setContent {
                MaterialTheme {
                    MemoryBlockSurface(block.value, true, {}, { block.value = it }, {}) { Text("Clip") }
                }
            }
            onNodeWithTag("block_menu_${block.value.id}").performClick()
            onNodeWithText("Edit description").performClick()
            onNodeWithTag("media_description").assertTextContains("Waves")
            onNodeWithTag("media_description").performTextInput("Big ")
            onNodeWithText("Cancel").performClick()

            onNodeWithTag("media_description").assertDoesNotExist()
            assertEquals("Waves", block.value.mediaAltText)
        }
}
