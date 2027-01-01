package app.logdate.wear.presentation.audio.components

import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.MaterialTheme
import app.logdate.ui.audio.waveform.SoundWaveformColors
import app.logdate.ui.audio.waveform.SoundWaveformDefaults

/** The watch theme's colors for a recording. [SoundWaveformDefaults] reads the phone's theme, which a watch doesn't set. */
@Composable
internal fun recordingBeadColors(): SoundWaveformColors {
    val scheme = MaterialTheme.colorScheme
    return SoundWaveformDefaults.colors(played = scheme.primary, ink = scheme.onSurfaceVariant, playhead = scheme.tertiary)
}
