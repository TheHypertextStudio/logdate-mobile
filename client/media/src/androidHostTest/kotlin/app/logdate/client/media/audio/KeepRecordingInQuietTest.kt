package app.logdate.client.media.audio

import android.content.Intent
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Keep recording, as the notification sends it to the recording service. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KeepRecordingInQuietTest {
    private val service = Robolectric.buildService(AudioRecordingService::class.java).create().get()

    private fun chooseKeepRecording() {
        service.onStartCommand(Intent().setAction(AudioRecordingService.SERVICE_ACTION_KEEP_RECORDING), 0, 1)
    }

    @Test
    fun `choosing it turns quiet stopping off and the recording goes on`() {
        service.mutableRecordingState.value = RecordingServiceState(isRecording = true)

        chooseKeepRecording()

        assertTrue(service.keepsRecordingInQuiet)
        assertTrue(service.recordingState.value.isRecording)
    }

    @Test
    fun `it does nothing once the recording has ended`() {
        chooseKeepRecording()

        assertFalse(service.keepsRecordingInQuiet)
    }
}
