package app.logdate.feature.onboarding.ui.opening

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay

@Composable
internal actual fun rememberSceneSound(): SceneSound? = remember { SceneSound(::playOnTrack) }

private suspend fun playOnTrack(
    wav: ByteArray,
    onProgress: (Float) -> Unit,
) {
    val clip = Wav.parse(wav) ?: return
    val track =
        AudioTrack
            .Builder()
            .setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            ).setAudioFormat(
                AudioFormat
                    .Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(clip.sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            ).setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(clip.length)
            .build()
    try {
        track.write(wav, clip.offset, clip.length)
        track.play()
        val frames = clip.length / 2
        while (true) {
            val played = track.playbackHeadPosition
            onProgress((played.toFloat() / frames).coerceIn(0f, 1f))
            if (played >= frames || track.playState != AudioTrack.PLAYSTATE_PLAYING) break
            delay(FRAME_MILLIS)
        }
    } finally {
        track.release()
    }
}

private const val FRAME_MILLIS = 16L
