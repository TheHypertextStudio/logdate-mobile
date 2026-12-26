package app.logdate.ui.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.logdate.client.repository.audio.AudioTagRepository
import app.logdate.client.repository.audio.isMostlySpeech
import app.logdate.client.repository.audio.soundNames
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.audio_sounds_two
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

/**
 * Where audio surfaces read the sounds recognized in a recording.
 *
 * `AudioPlaybackProvider` supplies it. It is null in previews and screenshot tests that don't.
 */
val LocalAudioTagRepository = compositionLocalOf<AudioTagRepository?> { null }

/**
 * What to call a recording with no words in it, such as "Rain and birds", or null when no sound in it was
 * recognized. A recording of rain has no transcript, so this is what tells it apart from the others.
 *
 * @param unlessSpoken Leaves out a recording that is mostly someone talking. Pass true where the words are not
 *   known, so a story told over music is not called "Music".
 */
@Composable
fun rememberSoundTitle(
    noteId: Uuid?,
    unlessSpoken: Boolean = false,
): String? {
    val repository = LocalAudioTagRepository.current
    val names by remember(repository, noteId, unlessSpoken) {
        if (repository == null || noteId == null) {
            flowOf(emptyList())
        } else {
            repository.observeTagsForNote(noteId).map { sounds ->
                if (unlessSpoken && sounds.isMostlySpeech()) emptyList() else sounds.soundNames(limit = 2)
            }
        }
    }.collectAsState(emptyList())
    return when (names.size) {
        0 -> null
        1 -> names.single()
        else -> stringResource(Res.string.audio_sounds_two, names[0], names[1].lowercase())
    }
}
