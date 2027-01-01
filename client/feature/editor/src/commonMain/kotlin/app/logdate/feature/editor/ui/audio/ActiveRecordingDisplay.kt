@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.logdate.client.media.audio.SoundSample
import app.logdate.client.media.audio.transcription.LiveTranscriptFrame
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.feature.editor.ui.layout.LocalEditorCorners
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.audio.waveform.LiveSoundWaveform
import app.logdate.ui.audio.waveform.SoundWaveformDefaults
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import kotlin.time.Duration

/**
 * A component that displays the active recording interface with controls.
 *
 * Layout (top to bottom):
 * The transcript is the primary surface. When transcription fails, it collapses and the
 * waveform takes its space without changing the recording or discarding captured text.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun ActiveRecordingDisplay(
    audioLevels: List<SoundSample>,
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
    /**
     * True when the live transcription attempt has failed (e.g. the on-device model
     * couldn't be loaded). Without this, a transcription failure was indistinguishable
     * from "still listening" -- the transcript pane just stayed on the same placeholder
     * forever, silently, with no indication anything had gone wrong. The recording
     * itself is unaffected; only the text conversion failed.
     */
    transcriptionHasError: Boolean = false,
    isPaused: Boolean = false,
    onClauseSettled: (() -> Unit)? = null,
    quietStopInSeconds: Int? = null,
    onKeepRecording: () -> Unit = {},
) {
    val heardWords = liveTranscriptFrame?.plainText?.takeIf { it.isNotBlank() } ?: transcriptionText
    var failedTranscriptExpanded by remember(transcriptionHasError) { mutableStateOf(false) }
    // Rain, music and a pause to think have no words, so the sound has the page until words arrive.
    val soundOnly = heardWords.isNullOrBlank() || (transcriptionHasError && !failedTranscriptExpanded)
    val wordsShare by animateFloatAsState(
        targetValue = if (soundOnly) 0f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "RecordingWordsShare",
    )
    val transcriptToggle: @Composable () -> Unit = {
        Presence(visible = transcriptionHasError && !heardWords.isNullOrBlank(), axis = PresenceAxis.Horizontal) {
            TranscriptToggle(collapsed = soundOnly, onClick = { failedTranscriptExpanded = !failedTranscriptExpanded })
        }
    }
    val status: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RecordingTranscriptStatus(
                isPaused = isPaused,
                isFinal = transcriptionIsFinal && !transcriptionHasError,
                isRefining = transcriptionIsRefining && !transcriptionHasError,
                audioLevel = if (isPaused) 0f else audioLevels.lastOrNull()?.level ?: 0f,
                modifier = Modifier.weight(1f).padding(vertical = 4.dp),
            )
            transcriptToggle()
        }
    }
    val words: @Composable () -> Unit = {
        Presence(value = heardWords.takeUnless { soundOnly }, axis = PresenceAxis.None) { text ->
            RecordedWords(
                text = text,
                liveFrame = liveTranscriptFrame,
                isRefining = transcriptionIsRefining,
                isPaused = isPaused,
                onClauseSettled = onClauseSettled,
            )
        }
    }
    val header: @Composable () -> Unit = {
        RecordingDockHeader(recordingDuration, isPaused, inputSelection, onInputSelected, onRestart)
    }
    val actions: @Composable () -> Unit = {
        Column(verticalArrangement = PresenceArrangement.spacedBy(8.dp)) {
            Presence(value = quietStopInSeconds) { seconds -> QuietStopNotice(seconds, onKeepRecording) }
            RecordingActions(isPaused, onPause, onFinish)
        }
    }

    BoxWithConstraints(modifier, propagateMinConstraints = true) {
        // The words keep most of the page. A phone on its side has room for only a small waveform.
        val dockWaveform = (maxHeight * .2f - 20.dp).coerceIn(SmallestDockWaveform, LargestDockWaveform)
        FoldableTabletopLayout(
            minPaneHeight = 220.dp,
            topPane = {
                WordsCard(share = wordsShare, modifier = Modifier.fillMaxSize().padding(bottom = 8.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = PresenceArrangement.spacedBy(16.dp)) {
                        status()
                        ContentSwap(targetState = soundOnly, modifier = Modifier.weight(1f)) { alone ->
                            if (alone) {
                                RecordingWaveform(audioLevels, isPaused, dockWaveform, Modifier.fillMaxSize())
                            } else {
                                words()
                            }
                        }
                    }
                }
            },
            bottomPane = {
                Column(
                    modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(16.dp),
                    verticalArrangement = PresenceArrangement.spacedBy(8.dp),
                ) {
                    header()
                    Presence(visible = !soundOnly) {
                        RecordingWaveform(audioLevels, isPaused, dockWaveform, Modifier.fillMaxWidth().height(dockWaveform))
                    }
                    actions()
                }
            },
            standardContent = {
                RecordingPage(
                    wordsShare = wordsShare,
                    dockWaveform = dockWaveform,
                    status = status,
                    words = words,
                    header = header,
                    waveform = { RecordingWaveform(audioLevels, isPaused, dockWaveform, Modifier.fillMaxSize()) },
                    actions = actions,
                )
            },
        )
    }
}

/** The waveform under the words, from a phone on its side to a phone held upright. */
private val SmallestDockWaveform = 56.dp
private val LargestDockWaveform = 136.dp

/** The tallest beads, however much room they have. */
private val TallestWaveform = 260.dp
private val WidestBead = 11.dp

/**
 * The words above and the sound below, sharing the height of the page.
 *
 * [wordsShare] goes from 0, where the waveform has all the room, to 1, where it is [dockWaveform] tall
 * and the words have the rest. It moves through every height between, so the first words push the
 * waveform down instead of replacing it.
 */
@Composable
private fun RecordingPage(
    wordsShare: Float,
    dockWaveform: Dp,
    status: @Composable () -> Unit,
    words: @Composable () -> Unit,
    header: @Composable () -> Unit,
    waveform: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        modifier = modifier.fillMaxSize(),
        content = {
            WordsCard(share = wordsShare) {}
            Box(propagateMinConstraints = true) { status() }
            Box(Modifier.clipToBounds()) { words() }
            Box(propagateMinConstraints = true) { header() }
            Box(Modifier.testTag("recording_waveform"), propagateMinConstraints = true) { waveform() }
            Box(propagateMinConstraints = true) { actions() }
        },
    ) { measurables, constraints ->
        val (card, statusRow, wordsArea, headerRow, waveformArea) = measurables
        val actionsRow = measurables.last()
        val edge = 16.dp.roundToPx()
        val gap = 8.dp.roundToPx()
        val inner = constraints.copy(minWidth = 0, maxWidth = (constraints.maxWidth - edge * 2).coerceAtLeast(0), minHeight = 0)
        val shownStatus = statusRow.measure(inner)
        val shownHeader = headerRow.measure(inner)
        val shownActions = actionsRow.measure(inner)

        val cardEdges = edge * 2
        val room =
            (constraints.maxHeight - cardEdges - shownStatus.height - shownHeader.height - shownActions.height - gap * 3 - edge)
                .coerceAtLeast(0)
        val docked = dockWaveform.roundToPx().coerceAtMost(room)
        val waveformHeight = lerp(room, docked, wordsShare.coerceIn(0f, 1f))
        val wordsHeight = room - waveformHeight

        val shownCard =
            card.measure(Constraints.fixed(constraints.maxWidth, cardEdges + shownStatus.height + wordsHeight))
        val wordsGap = edge.coerceAtMost(wordsHeight)
        val shownWords = wordsArea.measure(Constraints.fixed(inner.maxWidth, wordsHeight - wordsGap))
        val shownWaveform = waveformArea.measure(Constraints.fixed(inner.maxWidth, waveformHeight))

        layout(constraints.maxWidth, constraints.maxHeight) {
            shownCard.place(0, 0)
            shownStatus.placeRelative(edge, edge)
            shownWords.placeRelative(edge, edge + shownStatus.height + wordsGap)
            var y = shownCard.height + gap
            shownHeader.placeRelative(edge, y)
            y += shownHeader.height + gap
            shownWaveform.placeRelative(edge, y)
            y += waveformHeight + gap
            shownActions.placeRelative(edge, y)
        }
    }
}

/** The card behind the words. It fades away while there are none. */
@Composable
private fun WordsCard(
    share: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val color = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        modifier = modifier.testTag("recording_transcript_surface"),
        shape = RoundedCornerShape(LocalEditorCorners.current.cardRadius),
        color = color.copy(alpha = share.coerceIn(0f, 1f)),
        contentColor = MaterialTheme.colorScheme.onSurface,
        content = content,
    )
}

/** The sound arriving, with beads as big as the room allows. [docked] is its height under the words. */
@Composable
private fun RecordingWaveform(
    levels: List<SoundSample>,
    isPaused: Boolean,
    docked: Dp,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val shown = maxHeight.coerceAtMost(TallestWaveform)
        LiveSoundWaveform(
            levels = levels,
            isRecording = !isPaused,
            beadWidth = (maxOf(shown, docked) * .06f).coerceIn(SoundWaveformDefaults.BeadWidth, WidestBead),
            modifier = Modifier.clipToBounds().fillMaxWidth().height(shown),
        )
    }
}
