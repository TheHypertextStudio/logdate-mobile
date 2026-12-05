package app.logdate.feature.core.feedback

import app.logdate.client.sync.diagnostics.DiagnosticReportBundle
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import kotlin.coroutines.resume

/** Opens Mail through a `mailto:` link, which cannot carry attachments. */
class IosFeedbackComposer : FeedbackComposer {
    override val canAttachDiagnostics: Boolean = false
    override val deviceName: String? = null

    override suspend fun open(
        message: FeedbackMessage,
        diagnostics: DiagnosticReportBundle?,
    ): FeedbackDelivery {
        if (openUrl(message.mailtoUri)) return FeedbackDelivery.EMAIL
        return if (openUrl(FeedbackMessages.SUPPORT_PAGE)) FeedbackDelivery.SUPPORT_PAGE else FeedbackDelivery.FAILED
    }

    private suspend fun openUrl(value: String): Boolean {
        val url = NSURL.URLWithString(value) ?: return false
        return suspendCancellableCoroutine { continuation ->
            UIApplication.sharedApplication.openURL(
                url = url,
                options = emptyMap<Any?, Any>(),
                completionHandler = { opened -> if (continuation.isActive) continuation.resume(opened) },
            )
        }
    }
}
