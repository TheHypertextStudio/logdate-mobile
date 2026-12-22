package app.logdate.ui.timeline.newstuff

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.timeline.MomentMediaUiState
import kotlin.test.Test
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class TimelineMediaDescriptionTest {
    @Test
    fun aPhotoIsReadWithItsCaptionAndDate() =
        runDesktopComposeUiTest {
            val media =
                MomentMediaUiState(
                    uri = "file:///photo.jpg",
                    caption = "Mom at the lake",
                    capturedAt = Instant.parse("2025-03-13T15:30:00Z"),
                )
            setContent {
                LogDateTheme(dynamicColor = false) { TimelineMediaTile(media.toMediaItem(), aspectRatio = 1f) }
            }
            onNode(hasContentDescription("Photo, Mom at the lake, ", substring = true)).assertExists()
            onNode(hasContentDescription("13", substring = true)).assertExists()
        }
}
