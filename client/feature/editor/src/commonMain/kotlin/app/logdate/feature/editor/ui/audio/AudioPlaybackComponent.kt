@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.AudioDurationResolver
import app.logdate.feature.editor.ui.formatMediaDuration
import app.logdate.ui.audio.AudioContextProcessor
import app.logdate.ui.audio.AudioWaveformComponent
import app.logdate.ui.audio.rememberAudioContext
import app.logdate.ui.common.rememberControlledSliderState
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformIcons
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.capture_state_playback_failed
import logdate.client.feature.editor.generated.resources.capture_state_playback_start_failed
import logdate.client.feature.editor.generated.resources.generating_transcription
import logdate.client.feature.editor.generated.resources.pause
import logdate.client.feature.editor.generated.resources.play
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * A component that displays and controls audio playback.
 * Includes a play/pause button, progress slider, and time display.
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
    waveformEnabled: Boolean = true,
    showTranscription: Boolean = false,
    transcriptionText: String? = null,
    viewModel: AudioViewModel = koinViewModel(key = "entry-audio-playback"),
    knownDurationMs: Long = 0,
    contentPadding: Dp = 16.dp,
) {
    val durationResolver: AudioDurationResolver = koinInject()
    ValidatedAudioContent(
        audioUri,
        knownDurationMs,
        durationResolver::resolveDurationMs,
        modifier.padding(contentPadding),
    ) { duration ->
        ResolvedAudioPlaybackComponent(
            audioUri,
            Modifier,
            initiallyPlaying,
            waveformEnabled,
            showTranscription,
            transcriptionText,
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
    waveformEnabled: Boolean = true,
    showTranscription: Boolean = false,
    transcriptionText: String? = null,
    viewModel: AudioViewModel,
    resolvedDurationMs: Long,
) {
    // Get the current UI state from the view model
    val uiState by viewModel.uiState.collectAsState()

    val playbackFailed =
        uiState.currentUri == audioUri &&
            (
                uiState.error == Res.string.capture_state_playback_failed ||
                    uiState.error == Res.string.capture_state_playback_start_failed
            )
    ContentSwap(targetState = playbackFailed) { unavailable ->
        if (unavailable) {
            AudioUnavailableContent(
                resolvedDurationMs,
                onRetry = { viewModel.startPlayback(audioUri) },
                playbackFailure = true,
            )
        } else {
            AudioPlaybackControls(
                audioUri,
                modifier,
                initiallyPlaying,
                waveformEnabled,
                showTranscription,
                transcriptionText,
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
    waveformEnabled: Boolean,
    showTranscription: Boolean,
    transcriptionText: String?,
    viewModel: AudioViewModel,
    resolvedDurationMs: Long,
) {
    val audioContextProcessor: AudioContextProcessor = koinInject()
    val uiState by viewModel.uiState.collectAsState()
    val resolvedDuration = resolvedDurationMs.milliseconds

    val recordedAt = remember(audioUri) { Clock.System.now() }
    val waveformAmplitudes =
        rememberAudioContext(audioUri, resolvedDurationMs, recordedAt, processor = audioContextProcessor)
            ?.amplitudes
            .orEmpty()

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
                val progressDuration =
                    (uiState.playbackProgress * playbackState.totalDuration.inWholeMilliseconds).toLong()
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

    Column(
        modifier =
            modifier.fillMaxWidth(),
    ) {
        // Optional transcription display: a progress row until words arrive, then the words.
        val transcript = transcriptionText ?: uiState.transcription
        Presence(visible = showTranscription && (uiState.transcriptionInProgress || transcript != null)) {
            ContentSwap(
                targetState = if (uiState.transcriptionInProgress) null else transcript,
                contentKey = { it == null },
            ) { words ->
                when {
                    words == null -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp),
                        ) {
                            LoadingIndicator(
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(Res.string.generating_transcription),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    else -> {
                        Text(
                            text = words,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp),
                        )
                    }
                }
            }
        }

        // Audio waveform display if enabled
        Presence(visible = waveformEnabled) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(bottom = 8.dp),
            ) {
                AudioWaveformComponent(
                    audioLevels = waveformAmplitudes,
                    waveformColor = MaterialTheme.colorScheme.primary,
                    minHeight = 48.dp,
                    modifier = Modifier.fillMaxWidth(),
                )

                Presence(
                    visible = playbackState.progressPercentage > 0f,
                    modifier = Modifier.align(Alignment.CenterStart),
                    axis = PresenceAxis.None,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth(playbackState.progressPercentage)
                                .height(48.dp)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                    )
                }

                Slider(
                    state = rememberControlledSliderState(playbackState.progressPercentage),
                    onValueChange = { playbackState.seekToPercentage(it) },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.Center),
                    colors =
                        SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                            inactiveTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        ),
                )
            }
        }

        // Playback controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Play/pause button
            Surface(
                onClick = { playbackState.togglePlayback() },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier =
                    Modifier
                        .size(48.dp)
                        .semantics { role = Role.Button },
            ) {
                ContentSwap(
                    targetState =
                        playbackState.isLoading ||
                            (uiState.currentUri == audioUri && uiState.isPlaying != playbackState.isPlaying),
                    contentAlignment = Alignment.Center,
                ) { loading ->
                    if (loading) {
                        LoadingIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    } else {
                        Icon(
                            painter =
                                if (playbackState.isPlaying) {
                                    PlatformIcons.pause()
                                } else {
                                    PlatformIcons.play()
                                },
                            contentDescription =
                                if (playbackState.isPlaying) {
                                    stringResource(Res.string.pause)
                                } else {
                                    stringResource(Res.string.play)
                                },
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            // Time display
            Text(
                text = formatMediaDuration(playbackState.progress.inWholeMilliseconds, true),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.widthIn(min = 48.dp),
                maxLines = 1,
                softWrap = false,
            )

            // Only show slider if waveform is disabled
            ContentSwap(targetState = !waveformEnabled, modifier = Modifier.weight(1f)) { showSlider ->
                if (showSlider) {
                    Slider(
                        state = rememberControlledSliderState(playbackState.progressPercentage),
                        onValueChange = { playbackState.seekToPercentage(it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Spacer(modifier = Modifier.fillMaxWidth())
                }
            }

            // Total duration
            Text(
                text = formatMediaDuration(playbackState.totalDuration.inWholeMilliseconds, true),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.widthIn(min = 48.dp),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
