package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.AudioDurationResolver
import app.logdate.ui.audio.AudioContextProcessor
import app.logdate.ui.audio.PlayPauseButton
import app.logdate.ui.audio.PlayPauseButtonSize
import app.logdate.ui.audio.rememberAudioContext
import app.logdate.ui.audio.waveform.SoundScrubber
import app.logdate.ui.media.formatPlaybackTime
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.theme.Spacing
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.capture_state_playback_failed
import logdate.client.feature.editor.generated.resources.capture_state_playback_start_failed
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Plays a recording saved earlier: a play button, a waveform to move through, and the time.
 *
 * This implementation connects to the AudioViewModel to use the platform-specific
 * audio playback implementation instead of simulating playback.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun AudioPlaybackComponent(
    audioUri: String,
    modifier: Modifier = Modifier,
    initiallyPlaying: Boolean = false,
    viewModel: AudioViewModel = koinViewModel(key = "entry-audio-playback"),
    knownDurationMs: Long = 0,
    contentPadding: Dp = 16.dp,
) {
    val durationResolver: AudioDurationResolver = koinInject()
    ValidatedAudioContent(audioUri, knownDurationMs, durationResolver::resolveDurationMs, modifier.padding(contentPadding)) { duration ->
        ResolvedAudioPlaybackComponent(
            audioUri,
            Modifier,
            initiallyPlaying,
            viewModel,
            duration,
        )
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun ResolvedAudioPlaybackComponent(
    audioUri: String,
    modifier: Modifier = Modifier,
    initiallyPlaying: Boolean = false,
    viewModel: AudioViewModel,
    resolvedDurationMs: Long,
) {
    // Get the current UI state from the view model
    val uiState by viewModel.uiState.collectAsState()

    val playbackFailed =
        uiState.currentUri == audioUri &&
            (uiState.error == Res.string.capture_state_playback_failed || uiState.error == Res.string.capture_state_playback_start_failed)
    ContentSwap(targetState = playbackFailed) { unavailable ->
        if (unavailable) {
            AudioUnavailableContent(resolvedDurationMs, onRetry = { viewModel.startPlayback(audioUri) }, playbackFailure = true)
        } else {
            AudioPlaybackControls(
                audioUri,
                modifier,
                initiallyPlaying,
                viewModel,
                resolvedDurationMs,
            )
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun AudioPlaybackControls(
    audioUri: String,
    modifier: Modifier,
    initiallyPlaying: Boolean,
    viewModel: AudioViewModel,
    resolvedDurationMs: Long,
) {
    val audioContextProcessor: AudioContextProcessor = koinInject()
    val uiState by viewModel.uiState.collectAsState()
    val resolvedDuration = resolvedDurationMs.milliseconds

    val recordedAt = remember(audioUri) { Clock.System.now() }
    val waveformAmplitudes =
        rememberAudioContext(audioUri, resolvedDurationMs, recordedAt, processor = audioContextProcessor)?.amplitudes.orEmpty()

    // Create playback state that manages playback
    val playbackState =
        remember(audioUri) {
            // Create the state with a non-circular reference to the seek operation
            AudioPlaybackState(
                audioUri = audioUri,
                initialIsPlaying = initiallyPlaying,
                initialTotalDuration = resolvedDuration,
                onStartPlayback = { viewModel.startPlayback(audioUri) },
                onStopPlayback = { viewModel.pausePlaybackFor(audioUri) },
                onSeek = { duration, totalDuration ->
                    val ratio =
                        if (totalDuration > Duration.ZERO) {
                            (
                                duration.inWholeMilliseconds.toFloat() /
                                    totalDuration.inWholeMilliseconds.toFloat()
                            ).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                    viewModel.seekPlaybackFor(audioUri, ratio)
                },
            )
        }

    // Connect to platform-specific implementation
    LaunchedEffect(audioUri) {
        playbackState.updateLoadingState(true)

        playbackState.updateLoadingState(false)

        // Start playback if initially playing
        if (initiallyPlaying) {
            playbackState.startPlayback()
        }
    }

    LaunchedEffect(resolvedDuration) {
        if (resolvedDuration > Duration.ZERO) {
            playbackState.updateTotalDuration(resolvedDuration)
        }
    }

    // Observe the view model's playback progress
    LaunchedEffect(uiState) {
        // Update progress state from view model
        if (uiState.currentUri == audioUri) {
            playbackState.updatePlaybackState(uiState.isPlaying)
            if (uiState.playbackProgress > 0f && playbackState.totalDuration > Duration.ZERO) {
                val progressDuration = (uiState.playbackProgress * playbackState.totalDuration.inWholeMilliseconds).toLong()
                val newDuration = Duration.parse(progressDuration.toString() + "ms")
                playbackState.updateProgress(newDuration)
            }
        } else {
            playbackState.updatePlaybackState(false)
        }
    }

    // Handle errors from the view model
    LaunchedEffect(uiState.error) {
        if (uiState.error != null) {
            playbackState.setError(true)
        }
    }

    // Clean up on disposal
    DisposableEffect(audioUri) {
        onDispose {
            if (viewModel.uiState.value.currentUri == audioUri && viewModel.uiState.value.isPlaying) {
                viewModel.pausePlaybackFor(audioUri)
            }
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayPauseButton(
            isPlaying = playbackState.isPlaying,
            onClick = playbackState::togglePlayback,
            enabled = !playbackState.isLoading,
            size = PlayPauseButtonSize.Small,
            colors = IconButtonDefaults.filledTonalIconButtonColors(),
        )
        SoundScrubber(
            amplitudes = waveformAmplitudes,
            progress = playbackState.progressPercentage,
            durationMs = playbackState.totalDuration.inWholeMilliseconds,
            onSeek = playbackState::seekToPercentage,
            isPlaying = playbackState.isPlaying,
            modifier = Modifier.weight(1f).height(48.dp),
        )
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formatPlaybackTime(playbackState.progress.inWholeMilliseconds),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = formatPlaybackTime(playbackState.totalDuration.inWholeMilliseconds),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
