package app.logdate.feature.journals.ui.detail

import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class NoteViewerMakeStickerTest {
    private val at = Instant.parse("2026-03-01T12:00:00Z")
    private val shared = NoteViewerShared(noteId = Uuid.random(), createdAt = at, lastUpdated = at, location = null)

    @Test
    fun theToolbarOffersMakeAStickerForAPhoto() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var made = false
            setContent {
                LogDateTheme {
                    NoteViewerScaffoldContent(shared = shared, onGoBack = {}, onMakeSticker = { made = true }) { Text("photo") }
                }
            }

            onNodeWithTag(NOTE_VIEWER_MAKE_STICKER_TAG).performClick()

            assertTrue(made)
        }

    @Test
    fun theToolbarHasNoStickerActionWithoutAHostAction() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme {
                    NoteViewerScaffoldContent(shared = shared, onGoBack = {}) { Text("photo") }
                }
            }

            onAllNodesWithTag(NOTE_VIEWER_MAKE_STICKER_TAG).assertCountEquals(0)
        }
}
