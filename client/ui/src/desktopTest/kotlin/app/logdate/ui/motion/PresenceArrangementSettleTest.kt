package app.logdate.ui.motion

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PresenceArrangementSettleTest {
    @Test
    fun `a child thinner than the gap gets the whole gap once it has finished entering`() =
        runDesktopComposeUiTest(width = 400, height = 400) {
            var shown by mutableStateOf(false)
            setContent {
                Column(verticalArrangement = PresenceArrangement.spacedBy(24.dp)) {
                    Presence(visible = shown) {
                        Box(Modifier.fillMaxWidth().height(4.dp).testTag("bar"))
                    }
                    Box(Modifier.fillMaxWidth().height(40.dp).testTag("words"))
                }
            }
            shown = true
            mainClock.advanceTimeBy(5_000)
            waitForIdle()
            val bar = onNodeWithTag("bar").getBoundsInRoot()
            val words = onNodeWithTag("words").getBoundsInRoot()
            assertEquals(24f, (words.top - bar.bottom).value, 0.5f)
        }
}
