@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio.expansion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import app.logdate.client.awareness.daylight.DaylightPeriod
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.audio.model.AudioPalette
import app.logdate.ui.audio.model.AudioSegment
import app.logdate.ui.media.rememberAutoHidingControls
import app.logdate.ui.media.togglesControls
import app.logdate.ui.platform.ImmersiveSystemBarEffect
import app.logdate.ui.platform.PlatformIcons
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.close
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/**
 * Full-screen immersive audio playback experience.
 *
 * Features:
 * - Edge-to-edge palette gradient background
 * - Large waveform visualization
 * - Controls that hide while it plays, unless a screen reader is on
 * - Contextual time-of-day information
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun ImmersiveAudioScreen(
    amplitudes: List<Float>,
    progress: Float,
    isPlaying: Boolean,
    palette: AudioPalette,
    daylightPeriod: DaylightPeriod,
    durationMs: Long,
    createdAt: Instant,
    modifier: Modifier = Modifier,
    segments: List<AudioSegment> = emptyList(),
    detectedSounds: List<String> = emptyList(),
    onPlayPause: () -> Unit = {},
    onSeek: (Float) -> Unit = {},
    onSkipBack: () -> Unit = {},
    onSkipForward: () -> Unit = {},
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    onCrossSegment: () -> Unit = {},
    onClose: () -> Unit = {},
    outputSelection: MediaDeviceSelectionUiState? = null,
    onOutputDeviceSelected: (String) -> Unit = {},
) {
    ImmersiveSystemBarEffect()

    val controls = rememberAutoHidingControls(isPlaying)

    val seek: (Float) -> Unit = {
        controls.keepVisible()
        onSeek(it)
    }

    val backgroundColor = Color(palette.immersiveBackground)
    val onBackgroundColor = Color(palette.contentColor)

    val backgroundBrush =
        Brush.verticalGradient(
            colors =
                listOf(
                    backgroundColor,
                    lerp(backgroundColor, Color(palette.waveformGradientStart), 0.8f),
                    backgroundColor,
                ),
        )

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(backgroundBrush)
                .togglesControls(controls),
    ) {
        // Close button (always visible)
        IconButton(
            onClick = onClose,
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp),
        ) {
            Icon(
                painter = PlatformIcons.close(),
                contentDescription = stringResource(Res.string.close),
                tint = onBackgroundColor,
            )
        }

        FoldableTabletopLayout(
            modifier = Modifier.fillMaxSize(),
            topPane = {
                ImmersiveAudioContextPane(
                    amplitudes = amplitudes,
                    progress = progress,
                    palette = palette,
                    daylightPeriod = daylightPeriod,
                    durationMs = durationMs,
                    createdAt = createdAt,
                    segments = segments,
                    detectedSounds = detectedSounds,
                    onBackgroundColor = onBackgroundColor,
                    onSeek = seek,
                    onDragStart = {
                        controls.keepVisible()
                        onDragStart()
                    },
                    onDragEnd = onDragEnd,
                    onCrossSegment = onCrossSegment,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp)
                            .statusBarsPadding(),
                )
            },
            bottomPane = {
                ImmersiveAudioControlsPane(
                    progress = progress,
                    isPlaying = isPlaying,
                    palette = palette,
                    durationMs = durationMs,
                    onBackgroundColor = onBackgroundColor,
                    controlsVisible = controls.visible,
                    outputSelection = outputSelection,
                    onPlayPause = {
                        controls.keepVisible()
                        onPlayPause()
                    },
                    onSeek = seek,
                    onSkipBack = {
                        controls.keepVisible()
                        onSkipBack()
                    },
                    onSkipForward = {
                        controls.keepVisible()
                        onSkipForward()
                    },
                    onOutputDeviceSelected = onOutputDeviceSelected,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp)
                            .navigationBarsPadding(),
                )
            },
            standardContent = {
                FoldableBookLayout(
                    modifier = Modifier.fillMaxSize(),
                    minPaneWidth = 320.dp,
                    startPane = {
                        ImmersiveAudioContextPane(
                            amplitudes = amplitudes,
                            progress = progress,
                            palette = palette,
                            daylightPeriod = daylightPeriod,
                            durationMs = durationMs,
                            createdAt = createdAt,
                            segments = segments,
                            detectedSounds = detectedSounds,
                            onBackgroundColor = onBackgroundColor,
                            onSeek = seek,
                            onDragStart = {
                                controls.keepVisible()
                                onDragStart()
                            },
                            onDragEnd = onDragEnd,
                            onCrossSegment = onCrossSegment,
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 32.dp)
                                    .statusBarsPadding()
                                    .navigationBarsPadding(),
                        )
                    },
                    endPane = {
                        ImmersiveAudioControlsPane(
                            progress = progress,
                            isPlaying = isPlaying,
                            palette = palette,
                            durationMs = durationMs,
                            onBackgroundColor = onBackgroundColor,
                            controlsVisible = controls.visible,
                            outputSelection = outputSelection,
                            onPlayPause = {
                                controls.keepVisible()
                                onPlayPause()
                            },
                            onSeek = seek,
                            onSkipBack = {
                                controls.keepVisible()
                                onSkipBack()
                            },
                            onSkipForward = {
                                controls.keepVisible()
                                onSkipForward()
                            },
                            onOutputDeviceSelected = onOutputDeviceSelected,
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 32.dp)
                                    .statusBarsPadding()
                                    .navigationBarsPadding(),
                        )
                    },
                    standardContent = {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 32.dp)
                                    .statusBarsPadding()
                                    .navigationBarsPadding(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ImmersiveAudioContextPane(
                                amplitudes = amplitudes,
                                progress = progress,
                                palette = palette,
                                daylightPeriod = daylightPeriod,
                                durationMs = durationMs,
                                createdAt = createdAt,
                                segments = segments,
                                detectedSounds = detectedSounds,
                                onBackgroundColor = onBackgroundColor,
                                onSeek = seek,
                                onDragStart = {
                                    controls.keepVisible()
                                    onDragStart()
                                },
                                onDragEnd = onDragEnd,
                                onCrossSegment = onCrossSegment,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(32.dp))
                            ImmersiveAudioControlsPane(
                                progress = progress,
                                isPlaying = isPlaying,
                                palette = palette,
                                durationMs = durationMs,
                                onBackgroundColor = onBackgroundColor,
                                controlsVisible = controls.visible,
                                outputSelection = outputSelection,
                                onPlayPause = {
                                    controls.keepVisible()
                                    onPlayPause()
                                },
                                onSeek = seek,
                                onSkipBack = {
                                    controls.keepVisible()
                                    onSkipBack()
                                },
                                onSkipForward = {
                                    controls.keepVisible()
                                    onSkipForward()
                                },
                                onOutputDeviceSelected = onOutputDeviceSelected,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                )
            },
        )
    }
}
