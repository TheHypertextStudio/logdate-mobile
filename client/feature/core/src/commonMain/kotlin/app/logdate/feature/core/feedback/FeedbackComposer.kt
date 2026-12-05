package app.logdate.feature.core.feedback

import app.logdate.client.sync.diagnostics.DiagnosticReportBundle

/** Hands a feedback email to the platform's mail app, falling back to the support page. */
interface FeedbackComposer {
    /** Whether this platform can attach the diagnostic report to the email. */
    val canAttachDiagnostics: Boolean

    /** A short device model, such as "Google Pixel 9", or null where it isn't useful. */
    val deviceName: String?

    suspend fun open(
        message: FeedbackMessage,
        diagnostics: DiagnosticReportBundle?,
    ): FeedbackDelivery
}

enum class FeedbackDelivery {
    /** A mail app opened with the message filled in. */
    EMAIL,

    /** No mail app was available, so the support page opened instead. */
    SUPPORT_PAGE,

    /** Neither a mail app nor a browser could open. */
    FAILED,

    /** The diagnostic report could not be prepared, so nothing opened. */
    REPORT_FAILED,
}
