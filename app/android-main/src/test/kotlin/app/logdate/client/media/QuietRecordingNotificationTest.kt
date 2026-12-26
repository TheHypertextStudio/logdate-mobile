package app.logdate.client.media

import android.app.Application
import android.app.Notification
import android.content.ContextWrapper
import app.logdate.client.media.audio.AndroidAudioNotificationHandler
import io.mockk.every
import io.mockk.spyk
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the recording notification offers while a quiet recording is about to save itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class QuietRecordingNotificationTest {
    private val handler = AndroidAudioNotificationHandler(contextWithStrings())
    private val startedAt = System.currentTimeMillis() - 118_000

    private val Notification.title get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private val Notification.actionTitles get() = actions.map { it.title.toString() }
    private val Notification.countsDown get() = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)

    @Test
    fun `it offers to keep recording first and counts down to the end`() {
        val before = System.currentTimeMillis()
        val shown = handler.createRecordingNotification(isRecording = true, startTimeMillis = startedAt, quietStopInSeconds = 30)

        assertEquals("It's quiet here", shown.title)
        assertEquals(listOf("Keep recording", "Stop"), shown.actionTitles)
        assertTrue(shown.countsDown)
        assertTrue(shown.`when` >= before + 30_000)
    }

    @Test
    fun `it goes back to the recording time afterwards`() {
        val shown = handler.createRecordingNotification(isRecording = true, startTimeMillis = startedAt)

        assertEquals("Recording audio", shown.title)
        assertEquals(listOf("Pause", "Stop"), shown.actionTitles)
        assertFalse(shown.countsDown)
        assertEquals(startedAt, shown.`when`)
    }

    // The app's host tests omit merged resources; only resource lookup is substituted.
    private fun contextWithStrings() =
        spyk(ContextWrapper(RuntimeEnvironment.getApplication())).also { context ->
            every { context.getString(any()) } returns "Other"
            mapOf(
                R.string.audio_recording_notification_title to "Recording audio",
                R.string.audio_recording_notification_title_quiet to "It's quiet here",
                R.string.audio_recording_action_keep to "Keep recording",
                R.string.audio_recording_action_pause to "Pause",
                R.string.audio_recording_action_stop to "Stop",
            ).forEach { (id, words) -> every { context.getString(id) } returns words }
        }
}
