package app.logdate.ui.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onVisibilityChanged
import kotlin.uuid.Uuid

/** The recordings whose own play buttons are on screen, so the mini player never repeats one of them. */
@Stable
class PlaybackInView {
    private val shown = mutableStateListOf<Pair<Any, Uuid>>()

    operator fun contains(noteId: Uuid): Boolean = shown.any { it.second == noteId }

    internal fun show(
        place: Any,
        noteId: Uuid,
    ) {
        hide(place)
        shown += place to noteId
    }

    internal fun hide(place: Any) {
        shown.removeAll { it.first === place }
    }
}

/**
 * Put this on anything with its own play button for [noteId], such as a timeline card or the full player.
 * The mini player steps aside while at least half of it is on screen.
 */
@Composable
fun Modifier.playsInView(noteId: Uuid?): Modifier {
    if (noteId == null) return this
    val inView = LocalAudioPlaybackState.current.inView
    val place = remember(noteId) { Any() }
    DisposableEffect(inView, place) { onDispose { inView.hide(place) } }
    return onVisibilityChanged(minFractionVisible = .5f) { visible ->
        if (visible) inView.show(place, noteId) else inView.hide(place)
    }
}
