package app.logdate.feature.core.feedback

import app.logdate.client.sync.diagnostics.DiagnosticReportBundle
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.net.URI

/** Opens the default mail client through a `mailto:` link, which cannot carry attachments. */
class DesktopFeedbackComposer : FeedbackComposer {
    override val canAttachDiagnostics: Boolean = false
    override val deviceName: String? = null

    override suspend fun open(
        message: FeedbackMessage,
        diagnostics: DiagnosticReportBundle?,
    ): FeedbackDelivery =
        withContext(Dispatchers.IO) {
            val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
            when {
                desktop != null && attempt(desktop, Desktop.Action.MAIL) { desktop.mail(URI(message.mailtoUri)) } -> {
                    FeedbackDelivery.EMAIL
                }

                desktop != null &&
                    attempt(desktop, Desktop.Action.BROWSE) { desktop.browse(URI(FeedbackMessages.SUPPORT_PAGE)) } -> {
                    FeedbackDelivery.SUPPORT_PAGE
                }

                else -> {
                    FeedbackDelivery.FAILED
                }
            }
        }

    private fun attempt(
        desktop: Desktop,
        action: Desktop.Action,
        open: () -> Unit,
    ): Boolean {
        if (!desktop.isSupported(action)) return false
        return try {
            open()
            true
        } catch (failure: Exception) {
            Napier.w("Could not open feedback with $action", failure)
            false
        }
    }
}
