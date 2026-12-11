package app.logdate.wear.v2.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.uuid.Uuid

/**
 * The recording the player is preparing or playing, readable from work that must not touch it, such as
 * freeing space, without creating the player.
 */
class PlayingRecording {
    private val current = MutableStateFlow<Uuid?>(null)

    val id: StateFlow<Uuid?> = current.asStateFlow()

    fun update(id: Uuid?) {
        current.value = id
    }
}
