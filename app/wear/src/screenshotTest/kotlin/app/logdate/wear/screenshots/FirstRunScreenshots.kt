package app.logdate.wear.screenshots

import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.AppScaffold
import app.logdate.wear.v2.firstrun.FirstRunActions
import app.logdate.wear.v2.firstrun.FirstRunScreen
import app.logdate.wear.v2.firstrun.FirstRunState
import app.logdate.wear.v2.firstrun.PhoneStep
import app.logdate.wear.v2.theme.LogDateWearTheme
import com.android.tools.screenshot.PreviewTest

/** First-run steps at each watch size; on a small watch the buttons sit below the copy and scroll into view. */
class FirstRunScreenshots {
    @PreviewTest
    @WearScreenshotPreviewMatrix
    @WearLargeFontPreview
    @Composable
    fun F01_FirstRunWelcome() {
        FirstRunScene(FirstRunState.Welcome)
    }

    @PreviewTest
    @WearScreenshotPreviewMatrix
    @Composable
    fun F02_FirstRunLooking() {
        FirstRunScene(FirstRunState.Phone(PhoneStep.Looking))
    }

    @PreviewTest
    @WearScreenshotPreviewMatrix
    @WearLargeFontPreview
    @Composable
    fun F03_FirstRunNotFound() {
        FirstRunScene(FirstRunState.Phone(PhoneStep.NotFound))
    }

    @PreviewTest
    @WearScreenshotPreviewMatrix
    @Composable
    fun F04_FirstRunLinked() {
        FirstRunScene(FirstRunState.Phone(PhoneStep.Linked(returning = false)))
    }
}

@Composable
private fun FirstRunScene(state: FirstRunState) {
    LogDateWearTheme(dynamicColor = false) {
        AppScaffold(timeText = {}) {
            FirstRunScreen(state, FirstRunActions({}, {}, {}, {}), timeText = {})
        }
    }
}
