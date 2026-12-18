package app.logdate.feature.timeline.ui.details

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.ui.timeline.TimelineDayUiState
import kotlinx.datetime.LocalDate
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class TimelineEmptyDayTest {
    @Test
    fun aDayWithNothingInItSaysSo() =
        runComposeUiTest {
            setContent {
                MaterialTheme {
                    TimelineDayDetailPanel(
                        uiState = TimelineDayUiState(summary = "", date = LocalDate(2025, 1, 15)),
                        onExit = {},
                        modifier = Modifier.size(412.dp, 900.dp),
                    )
                }
            }

            onNodeWithText("Nothing was saved on this day.").assertIsDisplayed()
        }
}
