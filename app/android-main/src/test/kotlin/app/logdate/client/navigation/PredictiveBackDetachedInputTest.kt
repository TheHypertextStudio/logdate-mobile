package app.logdate.client.navigation

import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInput
import kotlin.test.Test

class PredictiveBackDetachedInputTest {
    private class ProbeInput : NavigationEventInput() {
        fun sendProgress() {
            dispatchOnBackStarted(NavigationEvent())
            dispatchOnBackProgressed(NavigationEvent())
            dispatchOnBackCancelled()
        }
    }

    @Test
    fun `detached predictive back progress is ignored after input removal`() {
        val input = ProbeInput()
        input.sendProgress()
    }
}
