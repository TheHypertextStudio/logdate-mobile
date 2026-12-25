package app.logdate.feature.journals.ui.detail

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class JournalGalleryGridTest {
    private val takenAt = Instant.parse("2025-07-19T15:00:00Z")

    @Test
    fun `each photo is a button that says what it shows and opens its entry`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val lake = EntryDisplayData.ImageEntry(Uuid.random(), takenAt, "file:///lake.jpg", caption = "", altText = "A still lake")
            val video = EntryDisplayData.VideoEntry(Uuid.random(), takenAt, "file:///waves.mp4", caption = "Waves")
            val opened = mutableListOf<Uuid>()
            setContent {
                LogDateTheme(dynamicColor = false) {
                    JournalGalleryGrid(listOf(lake, video), onOpenEntry = { opened += it })
                }
            }

            onNode(hasClickAction() and hasContentDescription("A still lake", substring = true)).performClick()
            onNode(hasClickAction() and hasContentDescription("Waves", substring = true)).performClick()

            runOnIdle { assertEquals(listOf(lake.id, video.id), opened) }
        }
}
