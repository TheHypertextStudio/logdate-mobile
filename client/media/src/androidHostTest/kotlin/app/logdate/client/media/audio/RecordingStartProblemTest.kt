package app.logdate.client.media.audio

import java.io.FileNotFoundException
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals

class RecordingStartProblemTest {
    @Test
    fun aFileErrorMeansTheRecordingCanNotBeWritten() {
        assertEquals(RecordingStartProblem.CANT_WRITE, recordingStartProblemOf(FileNotFoundException("recording.aac")))
        assertEquals(
            RecordingStartProblem.CANT_WRITE,
            recordingStartProblemOf(IllegalStateException("prepare failed", IOException("No space left on device"))),
        )
    }

    @Test
    fun aConfiguredRecorderThePlatformRefusesMeansTheMicrophoneIsBusy() {
        assertEquals(RecordingStartProblem.MICROPHONE_BUSY, recordingStartProblemOf(RuntimeException("start failed.")))
        assertEquals(RecordingStartProblem.MICROPHONE_BUSY, recordingStartProblemOf(IllegalStateException()))
    }
}
