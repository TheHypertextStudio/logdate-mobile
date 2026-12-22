package app.logdate.ui.permissions

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class LocationDisclosureTest {
    private var requests = 0

    @Test
    fun requestWaitsForTheDisclosureToBeAccepted() =
        runDesktopComposeUiTest {
            showRequest()
            onNodeWithText("Enable location").performClick()
            onNodeWithText(DISCLOSURE, substring = true).assertIsDisplayed()
            runOnIdle { assertEquals(0, requests) }

            onNodeWithText("Continue").performClick()
            runOnIdle { assertEquals(1, requests) }
            onNodeWithText(DISCLOSURE, substring = true).assertDoesNotExist()
        }

    @Test
    fun cancellingRequestsNothingAndTheNextTryExplainsAgain() =
        runDesktopComposeUiTest {
            showRequest()
            onNodeWithText("Enable location").performClick()
            onNodeWithText("Cancel").performClick()
            runOnIdle { assertEquals(0, requests) }

            onNodeWithText("Enable location").performClick()
            onNodeWithText(DISCLOSURE, substring = true).assertIsDisplayed()
            runOnIdle { assertEquals(0, requests) }
        }

    private fun ComposeUiTest.showRequest() {
        setContent {
            LogDateTheme {
                val request = rememberDisclosedLocationRequest { requests++ }
                Button(onClick = request) { Text("Enable location") }
            }
        }
    }

    private companion object {
        const val DISCLOSURE = "even when the app is closed or not in use"
    }
}
