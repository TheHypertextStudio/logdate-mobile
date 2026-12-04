package app.logdate.feature.core.sync

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** Sync review offers a way to reach support once something there can't be fixed in place. */
@OptIn(ExperimentalTestApi::class)
class SyncReviewContactSupportTest {
    @Test
    fun `sync review offers support only when something needs help`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var opened = 0
            var error by mutableStateOf(false)
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    DeletionRecoveryContent(
                        records = emptyList(),
                        savingId = null,
                        error = error,
                        loading = false,
                        onBack = {},
                        onSave = {},
                        onRetry = {},
                        onContactSupport = { opened++ },
                    )
                }
            }

            onNodeWithText("Contact support").assertDoesNotExist()
            error = true
            waitForIdle()
            onNodeWithText("Contact support").performClick()
            assertEquals(1, opened)
        }
}
