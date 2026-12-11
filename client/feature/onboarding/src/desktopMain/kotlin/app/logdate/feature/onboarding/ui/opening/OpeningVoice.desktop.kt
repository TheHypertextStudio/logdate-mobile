package app.logdate.feature.onboarding.ui.opening

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import javax.sound.sampled.AudioSystem

@Composable
internal actual fun rememberSceneSound(): SceneSound? = remember { SceneSound(::playOnClip) }

private suspend fun playOnClip(
    wav: ByteArray,
    onProgress: (Float) -> Unit,
) {
    val clip =
        withContext(Dispatchers.IO) {
            AudioSystem.getClip().apply { open(AudioSystem.getAudioInputStream(ByteArrayInputStream(wav))) }
        }
    try {
        clip.start()
        val frames = clip.frameLength.coerceAtLeast(1)
        while (clip.framePosition < frames) {
            onProgress(clip.framePosition.toFloat() / frames)
            delay(FRAME_MILLIS)
        }
        onProgress(1f)
    } finally {
        clip.close()
    }
}

private const val FRAME_MILLIS = 16L
