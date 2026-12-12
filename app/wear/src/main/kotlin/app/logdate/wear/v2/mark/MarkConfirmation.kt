package app.logdate.wear.v2.mark

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ConfirmationDialog
import androidx.wear.compose.material3.ConfirmationDialogContent
import androidx.wear.compose.material3.ConfirmationDialogDefaults
import androidx.wear.compose.material3.FailureConfirmationDialog
import androidx.wear.compose.material3.FailureConfirmationDialogContent
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.confirmationDialogCurvedText
import app.logdate.ui.glyphs.LogDateGlyph
import app.logdate.ui.glyphs.vector
import app.logdate.ui.motion.ContentSwap
import app.logdate.wear.R
import app.logdate.wear.v2.capture.StorageFullIcon

/** "Moment marked" with the mark glyph after Mark, or the failure, each for the dialog's usual few seconds. */
@Composable
fun MarkConfirmation(
    feedback: MarkFeedback,
    onDismiss: () -> Unit,
) {
    val marked = stringResource(R.string.wear_mark_saved)
    val failed = stringResource(R.string.wear_mark_failed)
    val full = stringResource(R.string.wear_capture_storage_full)
    val style = ConfirmationDialogDefaults.curvedTextStyle
    ConfirmationDialog(
        visible = feedback == MarkFeedback.MARKED,
        onDismissRequest = onDismiss,
        curvedText = { confirmationDialogCurvedText(marked, style) },
    ) {
        MarkGlyph()
    }
    FailureConfirmationDialog(
        visible = feedback == MarkFeedback.FAILED,
        onDismissRequest = onDismiss,
        curvedText = { confirmationDialogCurvedText(failed, style) },
    ) { ConfirmationDialogDefaults.GenericFailureIcon() }
    FailureConfirmationDialog(
        visible = feedback == MarkFeedback.STORAGE_FULL,
        onDismissRequest = onDismiss,
        curvedText = { confirmationDialogCurvedText(full, style) },
    ) { StorageFullIcon() }
}

/**
 * What [MarkConfirmation] shows, without the dialog window, for screenshots.
 *
 * Rendered by app/wear screenshotTest MarkConfirmationScreenshots, which SearchDeadCode does not treat as a root.
 */
@Suppress("unused", "FunctionName")
@Composable
fun MarkConfirmationContent(feedback: MarkFeedback) {
    val style = ConfirmationDialogDefaults.curvedTextStyle
    ContentSwap(targetState = feedback) { shown ->
        when (shown) {
            MarkFeedback.MARKED -> {
                val marked = stringResource(R.string.wear_mark_saved)
                ConfirmationDialogContent(curvedText = { confirmationDialogCurvedText(marked, style) }) { MarkGlyph() }
            }

            MarkFeedback.FAILED -> {
                val failed = stringResource(R.string.wear_mark_failed)
                FailureConfirmationDialogContent(
                    curvedText = { confirmationDialogCurvedText(failed, style) },
                ) { ConfirmationDialogDefaults.GenericFailureIcon() }
            }

            MarkFeedback.STORAGE_FULL -> {
                val full = stringResource(R.string.wear_capture_storage_full)
                FailureConfirmationDialogContent(curvedText = { confirmationDialogCurvedText(full, style) }) {
                    StorageFullIcon()
                }
            }

            MarkFeedback.NONE -> {}
        }
    }
}

@Composable
private fun MarkGlyph() {
    Icon(imageVector = LogDateGlyph.MARK.vector(), contentDescription = null, modifier = Modifier.size(MARK_GLYPH_SIZE))
}

private val MARK_GLYPH_SIZE = 32.dp
