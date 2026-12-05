package app.logdate.feature.core.feedback

import app.logdate.shared.model.diagnostics.DiagnosticContext
import app.logdate.shared.model.diagnostics.DiagnosticPlatform

/** Where a person opened feedback, so support can tell a general note from a failure report. */
enum class FeedbackTopic(
    internal val label: String,
) {
    GENERAL("Settings"),
    SYNC_REVIEW("Sync review"),
    RESTORE_FAILED("Restore failed"),
    EXPORT_FAILED("Export failed"),
}

/** An email the person reads and sends from their own mail app. */
data class FeedbackMessage(
    val recipient: String,
    val subject: String,
    val body: String,
) {
    /** RFC 6068 link for platforms that can only open a mail URL. */
    val mailtoUri: String
        get() = "mailto:$recipient?subject=${percentEncode(subject)}&body=${percentEncode(body.replace("\n", "\r\n"))}"
}

/**
 * Builds the feedback email. It carries only the app version, platform, OS version, device model and
 * where the person opened it. Journal content never enters the message; an optional diagnostic report
 * travels as a separate, already redacted attachment.
 */
object FeedbackMessages {
    const val SUPPORT_ADDRESS = "support@logdate.app"
    const val SUPPORT_PAGE = "https://logdate.app/support"

    fun compose(
        topic: FeedbackTopic,
        context: DiagnosticContext,
        deviceName: String?,
        diagnosticsAttached: Boolean,
        prompt: String,
    ): FeedbackMessage {
        val details = details(context, deviceName)
        val subject =
            buildString {
                append("LogDate feedback (")
                append(details.platform)
                append(' ')
                append(details.appVersion)
                if (topic != FeedbackTopic.GENERAL) append(", ").append(topic.label.lowercase())
                append(')')
            }
        val body =
            buildString {
                appendLine(prompt)
                appendLine()
                appendLine()
                appendLine("----")
                appendLine("App: ${details.appLine}")
                appendLine("System: ${details.systemLine}")
                details.device?.let { appendLine("Device: $it") }
                appendLine("Opened from: ${topic.label}")
                append("Diagnostic report: ")
                append(if (diagnosticsAttached) "attached" else "not attached")
            }
        return FeedbackMessage(SUPPORT_ADDRESS, subject, body)
    }

    /** The same values the email carries, for showing the person before they send it. */
    fun details(
        context: DiagnosticContext,
        deviceName: String?,
    ): FeedbackDetails {
        val appVersion = context.appVersion.joinToString(".").ifEmpty { "unknown version" }
        val platform = platformName(context.platform)
        val osVersion = context.osVersion.joinToString(".")
        return FeedbackDetails(
            appVersion = appVersion,
            appLine = context.appBuild?.let { "LogDate $appVersion ($it)" } ?: "LogDate $appVersion",
            platform = platform,
            systemLine = if (osVersion.isEmpty()) platform else "$platform $osVersion",
            device = deviceName?.let(::sanitizedDevice),
        )
    }

    private fun platformName(platform: DiagnosticPlatform): String =
        when (platform) {
            DiagnosticPlatform.ANDROID -> "Android"
            DiagnosticPlatform.IOS -> "iOS"
            DiagnosticPlatform.DESKTOP -> "Desktop"
            DiagnosticPlatform.SERVER, DiagnosticPlatform.UNKNOWN -> "Unknown platform"
        }

    private fun sanitizedDevice(name: String): String? =
        name
            .filter { it in ' '..'~' }
            .trim()
            .replace(Regex(" +"), " ")
            .take(MAX_DEVICE_LENGTH)
            .ifEmpty { null }

    private const val MAX_DEVICE_LENGTH = 64
}

/** Human-readable app and system details included in a feedback email. */
data class FeedbackDetails(
    val appVersion: String,
    val appLine: String,
    val platform: String,
    val systemLine: String,
    val device: String?,
)

private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

internal fun percentEncode(value: String): String =
    buildString {
        value.encodeToByteArray().forEach { byte ->
            val char = (byte.toInt() and 0xFF).toChar()
            if (char in UNRESERVED) {
                append(char)
            } else {
                append('%')
                append(HEX[(byte.toInt() shr 4) and 0x0F])
                append(HEX[byte.toInt() and 0x0F])
            }
        }
    }

private const val HEX = "0123456789ABCDEF"
