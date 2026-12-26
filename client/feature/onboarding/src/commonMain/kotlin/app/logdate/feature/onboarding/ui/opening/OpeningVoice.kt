package app.logdate.feature.onboarding.ui.opening

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import logdate.client.feature.onboarding.generated.resources.Res

/** Plays a short WAV clip, reporting how far through it is, and returns once it has finished. Cancelling stops it. */
internal fun interface SceneSound {
    suspend fun play(
        wav: ByteArray,
        onProgress: (Float) -> Unit,
    )
}

/** The device's speaker for the scene, or null where the scene stays silent. */
@Composable
internal expect fun rememberSceneSound(): SceneSound?

/**
 * The audio notes on the table, which play when tapped. Nothing says they do: it is there for the
 * person who tries.
 *
 * Only one plays at a time. Tapping the one that is playing stops it, and tapping another moves
 * the sound to it.
 */
@Stable
internal class SceneVoice(
    private val scope: CoroutineScope,
    private val sound: SceneSound?,
) {
    /** The piece that is playing, by its id in [OpeningCatalog]. */
    var playing by mutableStateOf<String?>(null)
        private set

    /** How far through its clip the playing piece is, from 0 to 1. */
    var progress by mutableFloatStateOf(0f)
        private set

    private var job: Job? = null

    fun tap(piece: OpeningPiece) {
        val content = piece.content as? VoiceContent ?: return
        val sound = sound ?: return
        val wasPlaying = playing == piece.id
        job?.cancel()
        playing = null
        progress = 0f
        if (wasPlaying) return
        playing = piece.id
        job =
            scope.launch {
                try {
                    val clip = Res.readBytes(content.clipPath())
                    sound.play(clip) { progress = it }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Napier.w("Could not play the opening's audio note", failure)
                } finally {
                    if (playing == piece.id) {
                        playing = null
                        progress = 0f
                    }
                }
            }
    }

    fun stop() {
        job?.cancel()
    }
}

internal val LocalSceneVoice = staticCompositionLocalOf<SceneVoice?> { null }

/** The clip an audio note plays: a few bars of "Happy Birthday" for the wish, a short chime for today's. */
private fun VoiceContent.clipPath(): String =
    if (heard ==
        SceneText.Wish
    ) {
        "files/opening_voice_wish.wav"
    } else {
        "files/opening_voice_today.wav"
    }
