package app.logdate.feature.editor.ui.video

import io.github.aakira.napier.Napier
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import java.awt.GraphicsEnvironment

/**
 * Single shared factory for the Desktop video player. Creating a
 * [MediaPlayerFactory] is non-trivial (it spins up libVLC) so the whole app
 * shares one instance and acquires fresh player objects from it as needed.
 *
 * Stays an `object` rather than a Koin singleton because VLCJ's native side
 * doesn't survive multiple factory teardown / restart cycles within a JVM.
 */
internal object VlcMediaPlayerFactory {
    @Volatile
    private var sharedFactory: MediaPlayerFactory? = null

    /**
     * Returns true when libVLC is available on the host. Some environments
     * (notably CI runners without libVLC installed) will throw on factory
     * construction — the caller treats that as "fall back to the external
     * system player" rather than crashing. A headless JVM has no display for the video surface,
     * and the embedded player would wait forever on the AWT thread, so it never uses libVLC.
     */
    fun isAvailable(): Boolean = !GraphicsEnvironment.isHeadless() && ensureFactory() != null

    fun newEmbeddedPlayer(): EmbeddedMediaPlayer? =
        if (GraphicsEnvironment.isHeadless()) null else ensureFactory()?.mediaPlayers()?.newEmbeddedMediaPlayer()

    @Synchronized
    private fun ensureFactory(): MediaPlayerFactory? {
        val existing = sharedFactory
        if (existing != null) return existing
        return runCatching { MediaPlayerFactory() }
            .onFailure { error ->
                Napier.w("VLCJ MediaPlayerFactory unavailable — falling back to system player", error)
            }.getOrNull()
            ?.also { sharedFactory = it }
    }
}
