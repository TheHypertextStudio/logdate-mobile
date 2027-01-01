@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.shared.model.Transcript
import app.logdate.ui.audio.PlayPauseButton
import app.logdate.ui.audio.rememberAudioContext
import app.logdate.ui.audio.rememberSoundTitle
import app.logdate.ui.audio.waveform.SoundWaveform
import app.logdate.ui.audio.waveform.SoundWaveformDefaults
import app.logdate.ui.media.formatPlaybackTime
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import app.logdate.ui.timeline.newstuff.TimelineTranscriptPreview
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A panel displaying an audio journal entry in story format.
 *
 * Shows the words when there are any, then a play button and the waveform, on a card tinted by the theme. [transcript] is frequently [Transcript.Pending]: transcription is eventual, not
 * guaranteed by the time a rewind is generated, so the panel must read fine either way.
 *
 * @param uri Playable URI of the recording
 * @param durationMs Recording length in milliseconds
 * @param transcript The transcript availability state
 * @param dateFormatted Formatted date string showing when the recording was made
 * @param recordedAt When the recording was made
 * @param isPlaying Whether this panel's recording is the one currently playing
 * @param playbackProgress Playback progress (0.0–1.0) while [isPlaying] is true
 * @param onTogglePlayback Invoked when the user taps the play/pause control
 * @param modifier Modifier for customizing the panel container
 */
@Composable
fun AudioNotePanel(
    sourceId: Uuid,
    uri: String,
    durationMs: Long,
    transcript: Transcript,
    dateFormatted: String,
    recordedAt: Instant,
    isPlaying: Boolean,
    playbackProgress: Float,
    onTogglePlayback: (Uuid, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val transcriptText = (transcript as? Transcript.Available)?.text
    val hasTranscript = !transcriptText.isNullOrBlank()
    val soundTitle = rememberSoundTitle(sourceId)
    val amplitudes = rememberAudioContext(uri, durationMs, recordedAt)?.amplitudes.orEmpty()
    RewindMemoryStage(modifier) { availableHeight ->
        RewindMemoryFrame(
            sourceId.toString(),
            RewindMemoryLoadState.Ready,
            Modifier
                .widthIn(max = RewindReadingMaxWidth)
                .fillMaxWidth()
                .heightIn(min = minOf(if (hasTranscript) 220.dp else 132.dp, availableHeight), max = availableHeight),
            backgroundColor = MaterialTheme.colorScheme.primaryContainer,
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onPrimaryContainer) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(Spacing.lg),
                    verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg),
                ) {
                    Presence(value = soundTitle.takeUnless { hasTranscript }) { sounds ->
                        Text(sounds, style = MaterialTheme.typography.headlineSmall)
                    }
                    Presence(value = transcriptText?.takeIf(String::isNotBlank)) { words ->
                        // A memory in Rewind is read from farther away than one in a day.
                        MaterialTheme(typography = MaterialTheme.typography.copy(bodyMedium = MaterialTheme.typography.titleMedium)) {
                            TimelineTranscriptPreview(sourceId, fallbackTranscript = words, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayPauseButton(isPlaying = isPlaying, onClick = { onTogglePlayback(sourceId, uri) })
                        SoundWaveform(
                            amplitudes = amplitudes,
                            progress = playbackProgress,
                            isPlaying = isPlaying,
                            colors = SoundWaveformDefaults.colors(ink = LocalContentColor.current),
                            modifier = Modifier.weight(1f).height(72.dp),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        Text(dateFormatted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text(formatPlaybackTime(durationMs), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
