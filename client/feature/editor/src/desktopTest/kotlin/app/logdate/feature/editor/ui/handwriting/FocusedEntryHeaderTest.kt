@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.handwriting

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.feature.editor.ui.editor.AutoSaveStatus
import app.logdate.feature.editor.ui.editor.CameraBlockUiState
import app.logdate.feature.editor.ui.editor.EntryBlockUiState
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.feature.editor.ui.editor.VideoBlockUiState
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class FocusedEntryHeaderTest {
    @Test
    fun `an opened photo, camera shot or video has no title naming its kind`() {
        val blocks: List<Pair<EntryBlockUiState, String>> =
            listOf(
                ImageBlockUiState(uri = "file:///photo.jpg") to "Photo",
                CameraBlockUiState(uri = "file:///shot.jpg") to "Camera",
                VideoBlockUiState(uri = "file:///clip.mp4") to "Video",
            )
        blocks.forEach { (block, kind) ->
            runDesktopComposeUiTest {
                setContent {
                    MaterialTheme {
                        FocusedEntryHeader(
                            block = block,
                            recording = false,
                            onDone = {},
                            onSave = {},
                            saveEnabled = true,
                            saving = false,
                            draftStatus = AutoSaveStatus.IDLE,
                        )
                    }
                }
                onNodeWithTag("entry_mode_focus").assertIsDisplayed()
                onAllNodesWithText(kind).assertCountEquals(0)
            }
        }
    }
}
