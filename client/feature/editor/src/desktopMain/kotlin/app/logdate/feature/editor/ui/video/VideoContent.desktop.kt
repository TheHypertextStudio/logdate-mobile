package app.logdate.feature.editor.ui.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.ui.common.AspectRatios
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.headingText
import app.logdate.ui.media.rememberAutoHidingControls
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import io.github.aakira.napier.Napier
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.add_a_video_to_your_entry
import logdate.client.feature.editor.generated.resources.choose_from_gallery
import logdate.client.feature.editor.generated.resources.editor_media_select_a_video_title
import logdate.client.feature.editor.generated.resources.play_video
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import uk.co.caprica.vlcj.player.component.CallbackMediaPlayerComponent
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.URI
import java.nio.file.Paths
import javax.swing.SwingUtilities
import kotlin.io.path.absolutePathString

private const val POSITION_POLL_MS = 250L

@Suppress("ktlint:standard:function-naming")
@Composable
actual fun VideoPlayerContent(
    uri: String,
    modifier: Modifier,
) {
    val vlcAvailable = remember { VlcMediaPlayerFactory.isAvailable() }
    @StaticBranch(StaticBranchReason.Platform)
    if (!vlcAvailable) {
        ExternalPlayerFallback(uri = uri, modifier = modifier)
        return
    }

    val component = remember(uri) { CallbackMediaPlayerComponent() }
    val mediaPlayer = remember(uri) { component.mediaPlayer() }

    var isPlaying by remember(uri) { mutableStateOf(false) }
    var isMuted by remember(uri) { mutableStateOf(false) }
    var positionMs by remember(uri) { mutableLongStateOf(0L) }
    var durationMs by remember(uri) { mutableLongStateOf(0L) }
    val mediaFiles = koinInject<MediaFileResolver>()

    // Load + parse the media so duration is available before play.
    LaunchedEffect(uri) {
        val resolvedPath = uriToPlayableMrl(uri, mediaFiles)
        if (resolvedPath != null) {
            mediaPlayer.media().prepare(resolvedPath)
        } else {
            Napier.w("Desktop video URI couldn't be resolved to a libVLC MRL: $uri")
        }
    }

    // Poll libVLC for the playhead — VLCJ's listener API works too but a 250ms
    // pulse keeps the slider smooth without burning a thread on every frame.
    LaunchedEffect(uri, isPlaying) {
        while (isPlaying) {
            positionMs = mediaPlayer.status().time().coerceAtLeast(0L)
            val total = mediaPlayer.status().length()
            if (total > 0) durationMs = total
            delay(POSITION_POLL_MS)
        }
    }

    DisposableEffect(uri) {
        onDispose {
            runCatching {
                mediaPlayer.controls().stop()
                component.release()
            }.onFailure { error ->
                Napier.w("Failed to release Desktop video player", error)
            }
        }
    }

    Box(
        modifier =
            modifier
                .aspectRatio(AspectRatios.WIDESCREEN)
                .background(Color.Black),
    ) {
        SwingPanel(
            factory = { component },
            modifier = Modifier.fillMaxSize(),
        )

        VideoControls(
            controls = rememberAutoHidingControls(isPlaying),
            isPlaying = isPlaying,
            isMuted = isMuted,
            positionMs = positionMs,
            durationMs = durationMs,
            onPlayPause = {
                if (isPlaying) mediaPlayer.controls().pause() else mediaPlayer.controls().play()
                isPlaying = !isPlaying
            },
            onSeek = { positionMs = it },
            onSeekFinished = { mediaPlayer.controls().setTime(positionMs) },
            onMutedChange = {
                isMuted = it
                mediaPlayer.audio().setMute(isMuted)
            },
        )
    }
}

/**
 * Fallback used when libVLC isn't bundled on this host (e.g. CI). Mirrors the
 * pre-VLCJ behavior: tap to hand off to the user's system player.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun ExternalPlayerFallback(
    uri: String,
    modifier: Modifier,
) {
    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
                .aspectRatio(AspectRatios.WIDESCREEN)
                .clickableButton { openVideo(uri) },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.62f),
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = stringResource(Res.string.play_video),
                modifier = Modifier.padding(18.dp).size(42.dp),
                tint = Color.White,
            )
        }
    }
}

/**
 * Convert a stored media string into an MRL libVLC will accept: an encoded file URL for local
 * media (including `logdate-media://` references), or the string itself for anything else.
 */
private fun uriToPlayableMrl(
    uri: String,
    mediaFiles: MediaFileResolver,
): String? = mediaFiles.filePath(uri)?.let { File(it).toURI().toString() } ?: uri

@Suppress("ktlint:standard:function-naming")
@Composable
actual fun VideoPickerContent(
    onVideoSelected: (uri: String, durationMs: Long) -> Unit,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val fileDialogTitle = stringResource(Res.string.editor_media_select_a_video_title)

    Card(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(AspectRatios.WIDESCREEN),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.VideoLibrary,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(Res.string.add_a_video_to_your_entry),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.headingText(),
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            openVideoDialog(fileDialogTitle) { file ->
                                file?.let { selected ->
                                    onVideoSelected(
                                        selected.toURI().toString(),
                                        probeDurationMs(selected),
                                    )
                                }
                            }
                        }
                    },
                ) {
                    Text(stringResource(Res.string.choose_from_gallery))
                }
            }
        }
    }
}

/**
 * Read a clip's duration via VLCJ without rendering. Returns 0 on hosts where
 * libVLC isn't bundled — the picker doesn't depend on duration to proceed.
 */
private fun probeDurationMs(file: File): Long {
    val player = VlcMediaPlayerFactory.newEmbeddedPlayer() ?: return 0L
    return try {
        if (!player.media().start(file.absolutePath)) {
            return 0L
        }
        // start() blocks until libVLC has parsed metadata.
        val length = player.status().length().coerceAtLeast(0L)
        player.controls().stop()
        length
    } catch (error: Exception) {
        Napier.w("Failed to probe Desktop video duration", error)
        0L
    } finally {
        runCatching { player.release() }
    }
}

private fun openVideo(uri: String) {
    runCatching {
        if (Desktop.isDesktopSupported()) {
            Desktop.getDesktop().browse(URI(uri))
        }
    }.onFailure { error ->
        Napier.e("Failed to open desktop video: $uri", error)
    }
}

private fun openVideoDialog(
    dialogTitle: String,
    callback: (File?) -> Unit,
) {
    SwingUtilities.invokeLater {
        val fileDialog =
            FileDialog(Frame()).apply {
                title = dialogTitle
                mode = FileDialog.LOAD
                isMultipleMode = false
                setFilenameFilter { _, name ->
                    val normalized = name.lowercase()
                    normalized.endsWith(".mp4") ||
                        normalized.endsWith(".mov") ||
                        normalized.endsWith(".m4v") ||
                        normalized.endsWith(".webm")
                }
            }

        fileDialog.isVisible = true

        val selectedFile =
            if (fileDialog.file != null) {
                File(Paths.get(fileDialog.directory, fileDialog.file).absolutePathString())
            } else {
                null
            }

        callback(selectedFile)
    }
}
