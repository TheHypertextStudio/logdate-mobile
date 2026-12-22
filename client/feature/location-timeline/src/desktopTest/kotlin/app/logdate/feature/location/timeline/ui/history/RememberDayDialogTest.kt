package app.logdate.feature.location.timeline.ui.history

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.text.UiText
import app.logdate.ui.permissions.backgroundLocationDisclosure
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class RememberDayDialogTest {
    private val events = mutableListOf<String>()

    @Test
    fun explainsBackgroundLocationBeforeAskingForAccess() =
        runDesktopComposeUiTest {
            show(needsLocation, recordingEnabled = false)
            onNodeWithText("even when the app is closed or not in use", substring = true).assertIsDisplayed()
            onNodeWithText("Allow location to record", substring = true).assertIsDisplayed()
            runOnIdle { assertEquals(emptyList(), events) }

            onNodeWithText("Allow location").performClick()
            runOnIdle { assertEquals(listOf("resolve"), events) }
        }

    @Test
    fun cancellingBeforeRecordingStartsLeavesTheSettingAlone() =
        runDesktopComposeUiTest {
            show(needsLocation, recordingEnabled = false)
            onNodeWithText("Pause recording").assertDoesNotExist()
            onNodeWithText("Cancel").performClick()
            runOnIdle { assertEquals(listOf("dismiss"), events) }
        }

    @Test
    fun recordingCanBePausedWhileItIsOn() =
        runDesktopComposeUiTest {
            show(needsLocation, recordingEnabled = true)
            onNodeWithText("Pause recording").performClick()
            runOnIdle { assertEquals(listOf("pause", "dismiss"), events) }
        }

    @Test
    fun startingTurnsRecordingOnOnceAccessIsReady() =
        runDesktopComposeUiTest {
            show(needsLocation.copy(ready = true, actionLabel = UiText.Raw("Start recording")), recordingEnabled = false)
            onNodeWithText("Start recording").performClick()
            runOnIdle { assertEquals(listOf("start", "resolve", "dismiss"), events) }
        }

    private val needsLocation =
        HistoryRecordingAccess(
            message = UiText.Raw("Allow location to record the places you visit."),
            actionLabel = UiText.Raw("Allow location"),
            resolve = { events += "resolve" },
            disclosure = backgroundLocationDisclosure,
        )

    private fun ComposeUiTest.show(
        access: HistoryRecordingAccess,
        recordingEnabled: Boolean,
    ) = setContent {
        LogDateTheme {
            RememberDayDialog(
                access = access,
                recordingEnabled = recordingEnabled,
                onStart = { events += "start" },
                onPause = { events += "pause" },
                onDismiss = { events += "dismiss" },
            )
        }
    }
}
