@file:OptIn(ExperimentalMaterial3Api::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.screenshots.components.settings_account

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.logdate.feature.core.feedback.FeedbackDetails
import app.logdate.feature.core.feedback.FeedbackSheetContent
import app.logdate.feature.core.feedback.FeedbackTopic
import app.logdate.feature.core.feedback.FeedbackUiState
import app.logdate.screenshots.common.ScreenshotPreviewMatrix
import app.logdate.screenshots.common.ScreenshotTestData.PHONE
import app.logdate.screenshots.common.ScreenshotTheme
import com.android.tools.screenshot.PreviewTest

private val details =
    FeedbackDetails(
        appVersion = "0.1.0",
        appLine = "LogDate 0.1.0 (1921533)",
        platform = "Android",
        systemLine = "Android 16",
        device = "Google Pixel 9",
    )

/** The sheet as it rests over the screen that opened it, without the modal window. */
@Composable
private fun FeedbackSheetFrame(
    state: FeedbackUiState,
    topic: FeedbackTopic,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f),
        ) {}
        Surface(
            modifier = Modifier.widthIn(max = BottomSheetDefaults.SheetMaxWidth).fillMaxWidth(),
            shape = BottomSheetDefaults.ExpandedShape,
            color = BottomSheetDefaults.ContainerColor,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BottomSheetDefaults.DragHandle()
                FeedbackSheetContent(
                    state = state,
                    topic = topic,
                    onIncludeDiagnosticsChange = {},
                    onWriteEmail = {},
                    onOpenSupportPage = {},
                )
            }
        }
    }
}

/** Opened from About: app details are listed and the diagnostic report starts off. */
@PreviewTest
@ScreenshotPreviewMatrix
@Preview(name = "Phone, 200% text", showBackground = true, device = PHONE, fontScale = 2f)
@Composable
fun FeedbackSheet_General() {
    ScreenshotTheme {
        FeedbackSheetFrame(FeedbackUiState(details = details, canAttachDiagnostics = true), FeedbackTopic.GENERAL)
    }
}

/** Opened from a failed restore with the report turned on, so its preview is offered. */
@PreviewTest
@ScreenshotPreviewMatrix
@Composable
fun FeedbackSheet_RestoreFailedWithReport() {
    ScreenshotTheme {
        FeedbackSheetFrame(
            FeedbackUiState(
                details = details,
                canAttachDiagnostics = true,
                includeDiagnostics = true,
                diagnosticsPreview = "Restoring backup: failed (archive unreadable).",
            ),
            FeedbackTopic.RESTORE_FAILED,
        )
    }
}
