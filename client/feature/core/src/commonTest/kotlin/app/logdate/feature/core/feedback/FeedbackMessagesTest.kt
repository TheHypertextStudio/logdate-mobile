package app.logdate.feature.core.feedback

import app.logdate.shared.model.diagnostics.DiagnosticContext
import app.logdate.shared.model.diagnostics.DiagnosticPlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedbackMessagesTest {
    private val android =
        DiagnosticContext(
            appBuild = 1921533,
            appVersion = listOf(0, 1, 0),
            platform = DiagnosticPlatform.ANDROID,
            osVersion = listOf(16),
        )

    @Test
    fun `general feedback goes to support with app and system details`() {
        val message =
            FeedbackMessages.compose(FeedbackTopic.GENERAL, android, "Google Pixel 9", false, "What happened?")

        assertEquals("support@logdate.app", message.recipient)
        assertEquals("LogDate feedback (Android 0.1.0)", message.subject)
        assertEquals(
            """
            What happened?


            ----
            App: LogDate 0.1.0 (1921533)
            System: Android 16
            Device: Google Pixel 9
            Opened from: Settings
            Diagnostic report: not attached
            """.trimIndent(),
            message.body,
        )
    }

    @Test
    fun `failure topics name the failure in the subject and body`() {
        val message = FeedbackMessages.compose(FeedbackTopic.RESTORE_FAILED, android, null, true, "Tell us")

        assertEquals("LogDate feedback (Android 0.1.0, restore failed)", message.subject)
        assertTrue("Opened from: Restore failed" in message.body)
        assertTrue("Diagnostic report: attached" in message.body)
        assertFalse("Device:" in message.body)
    }

    @Test
    fun `missing version details stay readable`() {
        val details =
            FeedbackMessages.details(DiagnosticContext(platform = DiagnosticPlatform.DESKTOP), deviceName = "  ")

        assertEquals("LogDate unknown version", details.appLine)
        assertEquals("Desktop", details.systemLine)
        assertNull(details.device)
    }

    @Test
    fun `device names are trimmed to printable text`() {
        val details = FeedbackMessages.details(android, "Acme\u0000  Phone\n${"x".repeat(100)}")

        assertEquals(64, details.device?.length)
        assertTrue(details.device!!.startsWith("Acme Phonexxx"))
    }

    @Test
    fun `mailto link encodes every reserved character`() {
        val message = FeedbackMessage("support@logdate.app", "A & B?", "Line 1\nCafé = 100%")

        assertEquals(
            "mailto:support@logdate.app?subject=A%20%26%20B%3F&body=Line%201%0D%0ACaf%C3%A9%20%3D%20100%25",
            message.mailtoUri,
        )
    }
}
