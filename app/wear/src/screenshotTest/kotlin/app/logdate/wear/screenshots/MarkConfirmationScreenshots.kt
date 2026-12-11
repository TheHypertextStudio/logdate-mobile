package app.logdate.wear.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.logdate.wear.R
import app.logdate.wear.v2.mark.MarkConfirmationContent
import app.logdate.wear.v2.mark.MarkFeedback
import app.logdate.wear.v2.theme.LogDateWearTheme
import com.android.tools.screenshot.PreviewTest

/** What Mark shows when it saves a mark, and each reason it can't. */
class MarkConfirmationScreenshots {
    @PreviewTest
    @WearAllSizesPreview
    @Composable
    fun M01_Marked() {
        DialogScene(MarkFeedback.MARKED)
    }

    @PreviewTest
    @WearAllSizesPreview
    @Composable
    fun M02_MarkFailed() {
        DialogScene(MarkFeedback.FAILED)
    }

    @PreviewTest
    @WearAllSizesPreview
    @Composable
    fun M03_MarkStorageFull() {
        DialogScene(MarkFeedback.STORAGE_FULL)
    }
}

@Composable
private fun DialogScene(feedback: MarkFeedback) {
    val failed = feedback != MarkFeedback.MARKED
    val text =
        stringResource(
            when (feedback) {
                MarkFeedback.FAILED -> R.string.wear_mark_failed
                MarkFeedback.STORAGE_FULL -> R.string.wear_capture_storage_full
                else -> R.string.wear_mark_saved
            },
        )
    LogDateWearTheme(dynamicColor = false) {
        SettledConfirmationScene(text = text, failed = failed) { MarkConfirmationContent(feedback) }
    }
}
