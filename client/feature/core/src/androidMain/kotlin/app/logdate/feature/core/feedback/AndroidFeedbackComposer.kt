package app.logdate.feature.core.feedback

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import app.logdate.client.sync.diagnostics.DiagnosticReportBundle
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Opens an email app only, never a generic share target, by sending through a `mailto:` selector.
 * The optional report rides as a private FileProvider attachment that expires with the local export.
 */
class AndroidFeedbackComposer(
    private val context: Context,
    private val prepareArchive: suspend (DiagnosticReportBundle) -> File?,
    private val startActivity: (Intent) -> Unit = { context.startActivity(it) },
    private val attachmentUri: (
        File,
    ) -> Uri = { FileProvider.getUriForFile(context, "${context.packageName}.provider", it) },
) : FeedbackComposer {
    override val canAttachDiagnostics: Boolean = true

    override val deviceName: String? = androidDeviceName(Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty())

    override suspend fun open(
        message: FeedbackMessage,
        diagnostics: DiagnosticReportBundle?,
    ): FeedbackDelivery {
        val archive =
            if (diagnostics != null) {
                prepareArchive(diagnostics) ?: return FeedbackDelivery.REPORT_FAILED
            } else {
                null
            }
        var handedOff = false
        try {
            return withContext(Dispatchers.Main) {
                try {
                    startActivity(emailIntent(message, archive?.let(attachmentUri)))
                    handedOff = true
                    FeedbackDelivery.EMAIL
                } catch (_: ActivityNotFoundException) {
                    openSupportPage()
                }
            }
        } finally {
            // Whatever stops the handoff (no mail app, a FileProvider error, cancellation), the private
            // report never outlives it.
            if (!handedOff) archive?.delete()
        }
    }

    private fun openSupportPage(): FeedbackDelivery =
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(FeedbackMessages.SUPPORT_PAGE))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            FeedbackDelivery.SUPPORT_PAGE
        } catch (_: ActivityNotFoundException) {
            Napier.w("No email app or browser could open feedback")
            FeedbackDelivery.FAILED
        }
}

/** "Google Pixel 9", without repeating a maker that the model name already starts with. */
internal fun androidDeviceName(
    manufacturer: String,
    model: String,
): String? {
    val maker = manufacturer.trim().replaceFirstChar { it.uppercase() }
    val name = model.trim()
    return when {
        name.isEmpty() -> maker.ifEmpty { null }
        maker.isEmpty() || name.startsWith(maker, ignoreCase = true) -> name
        else -> "$maker $name"
    }
}

internal fun emailIntent(
    message: FeedbackMessage,
    attachment: Uri?,
): Intent =
    Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_EMAIL, arrayOf(message.recipient))
        putExtra(Intent.EXTRA_SUBJECT, message.subject)
        putExtra(Intent.EXTRA_TEXT, message.body)
        if (attachment != null) {
            putExtra(Intent.EXTRA_STREAM, attachment)
            clipData = ClipData.newRawUri(null, attachment)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
