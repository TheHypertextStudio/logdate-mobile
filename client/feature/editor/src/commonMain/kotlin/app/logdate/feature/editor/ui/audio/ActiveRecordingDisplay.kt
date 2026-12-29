@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.transcription.LiveTranscriptFrame
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.ui.adaptive.FoldableTabletopLayout
import kotlin.time.Duration

private val TabletopMinPaneHeight = 220.dp
private val TranscriptPaneBottomSpacing = 8.dp
private const val SECONDS_PER_MINUTE = 60L
private const val TWO_DIGIT_PADDING = 2

/**
 * Displays the active recording interface with controls.
 *
 * The transcript is the primary surface. When transcription fails, it collapses and the
 * waveform takes its space without changing the recording or discarding captured text.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun ActiveRecordingDisplay(
    audioLevels: List<Float>,
    recordingDuration: Duration,
    onRestart: () -> Unit,
    onPause: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    inputSelection: MediaDeviceSelectionUiState? = null,
    onInputSelected: (String) -> Unit = {},
    transcriptionText: String? = null,
    liveTranscriptFrame: LiveTranscriptFrame? = null,
    transcriptionIsFinal: Boolean = false,
    transcriptionIsRefining: Boolean = false,
    transcriptionHasError: Boolean = false,
    isPaused: Boolean = false,
    onClauseSettled: (() -> Unit)? = null,
) {
    var failedTranscriptExpanded by remember(transcriptionHasError) { mutableStateOf(false) }
    val transcriptCollapsed = transcriptionHasError && !failedTranscriptExpanded
    FoldableTabletopLayout(
        modifier = modifier,
        minPaneHeight = TabletopMinPaneHeight,
        topPane = {
            ActiveRecordingTranscriptPane(
                transcriptionText = transcriptionText,
                liveTranscriptFrame = liveTranscriptFrame,
                audioLevels = audioLevels,
                transcriptionIsFinal = transcriptionIsFinal,
                transcriptionIsRefining = transcriptionIsRefining,
                transcriptionHasError = transcriptionHasError,
                isPaused = isPaused,
                collapsed = transcriptCollapsed,
                onToggleTranscript = { failedTranscriptExpanded = !failedTranscriptExpanded },
                onClauseSettled = onClauseSettled,
                modifier =
                    Modifier
                        .then(if (transcriptCollapsed) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                        .padding(bottom = TranscriptPaneBottomSpacing),
            )
        },
        bottomPane = {
            ActiveRecordingTransportPane(
                audioLevels = audioLevels,
                recordingDuration = recordingDuration,
                onRestart = onRestart,
                onPause = onPause,
                onFinish = onFinish,
                isPaused = isPaused,
                inputSelection = inputSelection,
                onInputSelected = onInputSelected,
                waveformFocused = transcriptCollapsed,
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .then(if (transcriptCollapsed) Modifier.fillMaxSize() else Modifier.fillMaxWidth()),
            )
        },
        standardContent = {
            Column(modifier = Modifier.fillMaxSize()) {
                ActiveRecordingTranscriptPane(
                    transcriptionText = transcriptionText,
                    liveTranscriptFrame = liveTranscriptFrame,
                    audioLevels = audioLevels,
                    transcriptionIsFinal = transcriptionIsFinal,
                    transcriptionIsRefining = transcriptionIsRefining,
                    transcriptionHasError = transcriptionHasError,
                    isPaused = isPaused,
                    collapsed = transcriptCollapsed,
                    onToggleTranscript = { failedTranscriptExpanded = !failedTranscriptExpanded },
                    onClauseSettled = onClauseSettled,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .then(if (transcriptCollapsed) Modifier else Modifier.weight(1f))
                            .padding(bottom = TranscriptPaneBottomSpacing),
                )
                ActiveRecordingTransportPane(
                    audioLevels = audioLevels,
                    recordingDuration = recordingDuration,
                    onRestart = onRestart,
                    onPause = onPause,
                    onFinish = onFinish,
                    isPaused = isPaused,
                    inputSelection = inputSelection,
                    onInputSelected = onInputSelected,
                    waveformFocused = transcriptCollapsed,
                    modifier = Modifier.fillMaxWidth().then(if (transcriptCollapsed) Modifier.weight(1f) else Modifier),
                )
            }
        },
    )
}

/** Formats [duration] as MM:SS, the elapsed-time format every recording surface uses. */
internal fun formatDuration(duration: Duration): String {
    val totalSeconds = duration.inWholeSeconds
    val minutes = (totalSeconds / SECONDS_PER_MINUTE).toString().padStart(TWO_DIGIT_PADDING, '0')
    val seconds = (totalSeconds % SECONDS_PER_MINUTE).toString().padStart(TWO_DIGIT_PADDING, '0')
    return "$minutes:$seconds"
}
