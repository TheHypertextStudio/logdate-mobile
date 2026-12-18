package app.logdate.ui.common

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class ActionFeedbackStateTest {
    @Test
    fun aFinishedActionShowsDoneThenResetsAfterTheDelay() =
        runTest {
            val feedback = ActionFeedbackState(backgroundScope)
            val gate = CompletableDeferred<Unit>()
            feedback.run { gate.await() }
            runCurrent()
            assertEquals(SettingsActionStatus.BUSY, feedback.status)

            gate.complete(Unit)
            runCurrent()
            assertEquals(SettingsActionStatus.SUCCEEDED, feedback.status)

            advanceTimeBy(ActionDoneResetDelay - 1.milliseconds)
            runCurrent()
            assertEquals(SettingsActionStatus.SUCCEEDED, feedback.status)
            advanceTimeBy(2.milliseconds)
            runCurrent()
            assertEquals(SettingsActionStatus.IDLE, feedback.status)
        }

    @Test
    fun aFailedActionStaysFailedSoTheButtonOffersARetry() =
        runTest {
            val feedback = ActionFeedbackState(backgroundScope)
            feedback.run { error("clipboard unavailable") }
            runCurrent()
            advanceTimeBy(ActionDoneResetDelay * 2)
            runCurrent()
            assertEquals(SettingsActionStatus.FAILED, feedback.status)

            feedback.run { }
            runCurrent()
            assertEquals(SettingsActionStatus.SUCCEEDED, feedback.status)
        }

    @Test
    fun tappingWhileBusyDoesNotRunTheActionTwice() =
        runTest {
            val feedback = ActionFeedbackState(backgroundScope)
            val gate = CompletableDeferred<Unit>()
            var runs = 0
            repeat(3) {
                feedback.run {
                    runs++
                    gate.await()
                }
                runCurrent()
            }
            assertEquals(1, runs)
        }

    @Test
    fun runningAgainWhileDoneRestartsTheResetTimer() =
        runTest {
            val feedback = ActionFeedbackState(backgroundScope)
            feedback.run { }
            runCurrent()
            advanceTimeBy(ActionDoneResetDelay - 500.milliseconds)
            feedback.run { }
            runCurrent()
            advanceTimeBy(ActionDoneResetDelay - 500.milliseconds)
            runCurrent()
            assertEquals(SettingsActionStatus.SUCCEEDED, feedback.status)
        }
}
