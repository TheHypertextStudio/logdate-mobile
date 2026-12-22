package app.logdate.feature.library.ui.detail

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class MediaDetailMakeStickerTest {
    private val noteId = Uuid.random()
    private val photo =
        MediaDetailUiState.ImageContent(
            mediaId = Uuid.random(),
            mediaRef = "file:///lake.jpg",
            createdAt = Instant.parse("2026-03-01T12:00:00Z"),
            location = null,
            sourceNoteId = noteId,
        )

    @Test
    fun theHeaderOffersMakeAStickerForAPhotoOnAPhone() = headerOffersMakeASticker(width = 411, height = 891)

    @Test
    fun theHeaderOffersMakeAStickerForAPhotoOnALargeWindow() = headerOffersMakeASticker(width = 1280, height = 800)

    private fun headerOffersMakeASticker(
        width: Int,
        height: Int,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        var made: Pair<String, Uuid?>? = null
        setContent {
            LogDateTheme {
                MediaDetailContent(state = photo, onBack = {}, onMakeSticker = { uri, note -> made = uri to note })
            }
        }

        onNodeWithTag(MAKE_STICKER_HEADER_TAG).performClick()

        assertEquals("file:///lake.jpg" to noteId, made)
    }

    @Test
    fun fullScreenOffersMakeAStickerForAPhoto() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var made: Pair<String, Uuid?>? = null
            setContent {
                LogDateTheme {
                    MediaDetailContent(state = photo, onBack = {}, onMakeSticker = { uri, note -> made = uri to note })
                }
            }

            onNodeWithContentDescription("View full screen").performClick()
            onNodeWithTag(MAKE_STICKER_ACTION_TAG).performClick()

            assertEquals("file:///lake.jpg" to noteId, made)
        }

    @Test
    fun aVideoOffersNoSticker() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val video =
                MediaDetailUiState.VideoContent(
                    mediaId = Uuid.random(),
                    mediaRef = "file:///waves.mp4",
                    createdAt = photo.createdAt,
                    location = null,
                )
            setContent {
                LogDateTheme {
                    MediaDetailContent(state = video, onBack = {}, onMakeSticker = { _, _ -> })
                }
            }

            onAllNodesWithTag(MAKE_STICKER_HEADER_TAG).assertCountEquals(0)
        }

    @Test
    fun noActionAppearsWhenStickersAreNotOffered() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme {
                    MediaDetailContent(state = photo, onBack = {}, onMakeSticker = null)
                }
            }

            onAllNodesWithTag(MAKE_STICKER_ACTION_TAG).assertCountEquals(0)
            onAllNodesWithTag(MAKE_STICKER_HEADER_TAG).assertCountEquals(0)
        }
}
