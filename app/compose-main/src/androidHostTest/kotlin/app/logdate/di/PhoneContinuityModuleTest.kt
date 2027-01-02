package app.logdate.di

import app.logdate.client.media.audio.AudioPlaybackManager
import app.logdate.client.media.audio.AudioPlaybackMetadata
import app.logdate.client.sync.continuity.HandoffFailure
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class PhoneContinuityModuleTest {
    @Test
    fun `startPhonePlaybackHandoff fails cleanly when playback manager is not AndroidAudioPlaybackManager`() =
        runTest {
            val result =
                startPhonePlaybackHandoff(
                    playback = PlainAudioPlaybackManager(),
                    path = "/nonexistent.m4a",
                    id = Uuid.random(),
                    positionMs = 1_000L,
                    speed = 1.0f,
                )

            assertEquals(HandoffFailure.PLAYBACK_FAILED, result)
        }
}

private class PlainAudioPlaybackManager : AudioPlaybackManager {
    override fun startPlayback(
        uri: String,
        metadata: AudioPlaybackMetadata?,
        onProgressUpdated: (Float) -> Unit,
        onPlaybackCompleted: () -> Unit,
    ) = Unit

    override fun pausePlayback() = Unit

    override fun stopPlayback() = Unit

    override fun seekTo(position: Float) = Unit

    override fun release() = Unit
}
