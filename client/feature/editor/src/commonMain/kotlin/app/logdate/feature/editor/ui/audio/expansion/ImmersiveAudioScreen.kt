@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio.expansion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.client.awareness.daylight.DaylightPeriod
import app.logdate.client.media.audio.SoundSample
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.media.rememberAutoHidingControls
import app.logdate.ui.media.togglesControls
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.close
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/**
 * One recording on the whole screen, on a background tinted by the theme.
 *
 * The waveform is the only position control: dragging it moves through the recording. The buttons
 * hide while it plays, unless a screen reader is on, and the waveform and times stay. A half-folded
 * phone keeps the recording above the fold, or beside it, and the buttons on the other half.
 */
@Composable
fun ImmersiveAudioScreen(
    amplitudes: List<SoundSample>,
    progress: Float,
    isPlaying: Boolean,
    daylightPeriod: DaylightPeriod,
    durationMs: Long,
    createdAt: Instant,
    modifier: Modifier = Modifier,
    detectedSounds: List<String> = emptyList(),
    onPlayPause: () -> Unit = {},
    onSeek: (Float) -> Unit = {},
    onSkipBack: () -> Unit = {},
    onSkipForward: () -> Unit = {},
    onClose: () -> Unit = {},
    outputSelection: MediaDeviceSelectionUiState? = null,
    onOutputDeviceSelected: (String) -> Unit = {},
) {
    val controls = rememberAutoHidingControls(isPlaying)

    fun keepingControls(action: () -> Unit): () -> Unit =
        {
            controls.keepVisible()
            action()
        }

    val recording: @Composable (Modifier) -> Unit = { paneModifier ->
        ImmersiveAudioRecordingPane(
            amplitudes = amplitudes,
            progress = progress,
            isPlaying = isPlaying,
            daylightPeriod = daylightPeriod,
            durationMs = durationMs,
            createdAt = createdAt,
            detectedSounds = detectedSounds,
            onSeek = {
                controls.keepVisible()
                onSeek(it)
            },
            modifier = paneModifier,
        )
    }
    val buttons: @Composable (Modifier) -> Unit = { paneModifier ->
        ImmersiveAudioControlsPane(
            isPlaying = isPlaying,
            controlsVisible = controls.visible,
            outputSelection = outputSelection,
            onPlayPause = keepingControls(onPlayPause),
            onSkipBack = keepingControls(onSkipBack),
            onSkipForward = keepingControls(onSkipForward),
            onOutputDeviceSelected = onOutputDeviceSelected,
            modifier = paneModifier,
        )
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.primaryContainer)
                .togglesControls(controls),
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onPrimaryContainer) {
            val pane = Modifier.fillMaxSize().padding(horizontal = Spacing.xl)
            FoldableTabletopLayout(
                modifier = Modifier.fillMaxSize(),
                topPane = { recording(pane.statusBarsPadding()) },
                bottomPane = { buttons(pane.navigationBarsPadding()) },
                standardContent = {
                    val wholePane = pane.statusBarsPadding().navigationBarsPadding()
                    FoldableBookLayout(
                        modifier = Modifier.fillMaxSize(),
                        minPaneWidth = 320.dp,
                        startPane = { recording(wholePane) },
                        endPane = { buttons(wholePane) },
                        standardContent = {
                            BoxWithConstraints(wholePane) {
                                ContentSwap(
                                    targetState = maxHeight < SideBySideBelowHeight && maxWidth >= SideBySideMinWidth,
                                    modifier = Modifier.fillMaxSize(),
                                    label = "ImmersiveAudioLayout",
                                ) { sideBySide ->
                                    if (sideBySide) {
                                        Row(
                                            modifier = Modifier.fillMaxSize(),
                                            horizontalArrangement = Arrangement.spacedBy(Spacing.xl),
                                        ) {
                                            recording(Modifier.fillMaxHeight().weight(1f))
                                            buttons(Modifier.fillMaxHeight())
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier.fillMaxSize(),
                                            verticalArrangement = Arrangement.Center,
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            recording(Modifier.fillMaxWidth().weight(1f, fill = false))
                                            Spacer(Modifier.height(Spacing.lg))
                                            buttons(Modifier.fillMaxWidth())
                                        }
                                    }
                                }
                            }
                        },
                    )
                },
            )
            IconButton(
                onClick = onClose,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(Spacing.md),
            ) {
                Icon(painter = PlatformIcons.close(), contentDescription = stringResource(Res.string.close))
            }
        }
    }
}

/** A phone on its side is too short to stack the controls under the waveform. */
private val SideBySideBelowHeight = 480.dp
private val SideBySideMinWidth = 560.dp
