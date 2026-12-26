package app.logdate.feature.core.feedback

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.feature.core.settings.ui.AdvancedSettingsContent
import app.logdate.feature.core.settings.updates.AppUpdateUiState
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A beta tester reaches support from About and from the places where something went wrong, sees
 * what the email will carry, and decides whether the diagnostic report goes with it.
 */
@OptIn(ExperimentalTestApi::class)
class FeedbackSheetContentTest {
    private val details =
        FeedbackDetails(
            appVersion = "0.1.0",
            appLine = "LogDate 0.1.0 (1921533)",
            platform = "Android",
            systemLine = "Android 16",
            device = "Google Pixel 9",
        )

    @Test
    fun `the sheet shows the app details and leaves the report off`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var toggled: Boolean? = null
            var writes = 0
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    FeedbackSheetContent(
                        state = FeedbackUiState(details = details, canAttachDiagnostics = true),
                        topic = FeedbackTopic.GENERAL,
                        onIncludeDiagnosticsChange = { toggled = it },
                        onWriteEmail = { writes++ },
                        onOpenSupportPage = {},
                    )
                }
            }

            onNodeWithText("LogDate 0.1.0 (1921533)\u2003Android 16\u2003Google Pixel 9").assertExists()
            onNodeWithText("Attach diagnostic report").assertIsOff().performClick()
            assertEquals(true, toggled)
            onNodeWithText("Preview the report").assertDoesNotExist()
            onNodeWithText("Write email").performClick()
            assertEquals(1, writes)
        }

    @Test
    fun `failure topics ask for support and offer a preview once the report is on`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    FeedbackSheetContent(
                        state =
                            FeedbackUiState(
                                details = details,
                                canAttachDiagnostics = true,
                                includeDiagnostics = true,
                                diagnosticsPreview = "No saved sync events.",
                            ),
                        topic = FeedbackTopic.RESTORE_FAILED,
                        onIncludeDiagnosticsChange = {},
                        onWriteEmail = {},
                        onOpenSupportPage = {},
                    )
                }
            }

            onNodeWithText("Contact support").assertExists()
            onNodeWithText("Preview the report").performClick()
            onNodeWithText("No saved sync events.").assertExists()
        }

    @Test
    fun `platforms without attachments never offer the report and explain a failed open`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    FeedbackSheetContent(
                        state =
                            FeedbackUiState(
                                details = details,
                                canAttachDiagnostics = false,
                                delivery = FeedbackDelivery.FAILED,
                            ),
                        topic = FeedbackTopic.GENERAL,
                        onIncludeDiagnosticsChange = {},
                        onWriteEmail = {},
                        onOpenSupportPage = {},
                    )
                }
            }

            onNodeWithText("Attach diagnostic report").assertDoesNotExist()
            onNodeWithText("No email app or browser could open. Write to support@logdate.app.").assertExists()
        }

    @Test
    fun `about offers send feedback`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var opened = 0
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    AdvancedSettingsContent(
                        onBack = {},
                        appUpdateUiState = AppUpdateUiState(currentVersionName = "0.1.0"),
                        onCheckForAppUpdates = {},
                        onCompleteAppUpdate = {},
                        onSendFeedback = { opened++ },
                    )
                }
            }

            onNodeWithText("Send feedback").performClick()
            assertEquals(1, opened)
        }
}
