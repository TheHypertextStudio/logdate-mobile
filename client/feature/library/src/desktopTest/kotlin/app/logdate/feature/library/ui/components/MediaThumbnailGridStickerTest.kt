package app.logdate.feature.library.ui.components

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The Library grid's right-click menu offers Make a sticker on photos only. */
@OptIn(ExperimentalTestApi::class)
class MediaThumbnailGridStickerTest {
    private val noteId = Uuid.random()
    private val takenAt = Instant.parse("2026-03-01T12:00:00Z")
    private val photo = LibraryMediaItem(Uuid.random(), "file:///lake.jpg", isVideo = false, timestamp = takenAt, noteIds = listOf(noteId))
    private val clip = LibraryMediaItem(Uuid.random(), "file:///waves.mp4", isVideo = true, timestamp = takenAt, noteIds = listOf(noteId))

    @Test
    fun rightClickingAPhotoOffersMakeAStickerForItAndItsNote() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var made: Pair<String, Uuid?>? = null
            setContent {
                LogDateTheme {
                    MediaThumbnailGrid(
                        groups = listOf(LibraryGridGroup(YearMonth(2026, 3), listOf(photo, clip))),
                        onItemClick = {},
                        onMakeSticker = { uri, note -> made = uri to note },
                    )
                }
            }

            onNodeWithContentDescription("Photo from", substring = true).performMouseInput { rightClick() }
            onNodeWithText("Make a sticker").performClick()

            assertEquals("file:///lake.jpg" to noteId, made)
        }

    @Test
    fun rightClickingAVideoOffersNoSticker() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme {
                    MediaThumbnailGrid(
                        groups = listOf(LibraryGridGroup(YearMonth(2026, 3), listOf(photo, clip))),
                        onItemClick = {},
                        onMakeSticker = { _, _ -> },
                    )
                }
            }

            onNodeWithContentDescription("Video from", substring = true).performMouseInput { rightClick() }

            onNodeWithText("Make a sticker").assertDoesNotExist()
        }
}
