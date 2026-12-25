package app.logdate.feature.location.timeline.ui.history

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.client.text.toUiText
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class HistoryPhotosTest {
    private val photos =
        List(20) {
            HistoryMemoryUi(
                id = Uuid.random(),
                title = "Lake".toUiText(),
                kind = HistoryMemoryKind.Image,
                thumbnailUri = "file:///lake-$it.jpg",
            )
        }
    private val morePhotos = hasContentDescription("Show ", substring = true)

    @Test
    fun `the photos of a place all show once the rest are asked for`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    HistoryMemoriesShowcase(
                        photos,
                        onOpenMemory = {},
                        modifier = Modifier.width(379.dp).verticalScroll(rememberScrollState()),
                    )
                }
            }

            onNode(morePhotos).performClick()
            waitForIdle()

            onNode(morePhotos).assertDoesNotExist()
            assertEquals(photos.size, onAllNodesWithContentDescription("Lake").fetchSemanticsNodes().size)
        }

    @Test
    fun `the photos that do not fit a visit open the visit`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val opened = mutableListOf<String>()
            setContent {
                LogDateTheme(dynamicColor = false) {
                    HistoryTimelineItem(
                        item =
                            HistoryItemUi(
                                id = "visit",
                                kind = HistoryItemKind.Visit,
                                title = "Golden Gate Park".toUiText(),
                                timeLabel = "2:10 PM".toUiText(),
                                memories = photos,
                            ),
                        isSelected = false,
                        actions = HumanLocationHistoryActions(onOpenDetail = { opened += it }),
                    )
                }
            }

            onNode(morePhotos).performClick()

            runOnIdle { assertEquals(listOf("visit"), opened) }
        }
}
