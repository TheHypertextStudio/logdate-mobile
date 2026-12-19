package app.logdate.ui.audio

import app.logdate.client.repository.transcription.TranscriptionStatus
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.audio_transcription_now
import logdate.client.ui.generated.resources.audio_transcription_retry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TranscriptStatusActionTest {
    @Test
    fun aQueuedRecordingOffersToTranscribeNow() {
        assertEquals(Res.string.audio_transcription_now, transcriptStatusAction(TranscriptionStatus.PENDING))
    }

    @Test
    fun aFailedRecordingOffersARetry() {
        assertEquals(Res.string.audio_transcription_retry, transcriptStatusAction(TranscriptionStatus.FAILED))
    }

    @Test
    fun runningAndFinishedRecordingsOfferNothing() {
        assertNull(transcriptStatusAction(TranscriptionStatus.IN_PROGRESS))
        assertNull(transcriptStatusAction(TranscriptionStatus.COMPLETED))
        assertNull(transcriptStatusAction(null))
    }
}
