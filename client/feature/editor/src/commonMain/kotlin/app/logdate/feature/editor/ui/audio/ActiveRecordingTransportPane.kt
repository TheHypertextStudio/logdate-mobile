@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.client.media.device.MediaDeviceCategory
import app.logdate.client.media.device.MediaDeviceKind
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.client.text.asString
import app.logdate.feature.editor.ui.layout.LocalEditorCorners
import app.logdate.ui.common.buttonRole
import app.logdate.ui.media.MediaDeviceSelectorSheet
import app.logdate.ui.media.MediaDeviceSelectorTags
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformSheet
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.change_microphone
import logdate.client.feature.editor.generated.resources.finish
import logdate.client.feature.editor.generated.resources.microphone
import logdate.client.feature.editor.generated.resources.recorder_bubble_pause
import logdate.client.feature.editor.generated.resources.recorder_bubble_resume
import logdate.client.feature.editor.generated.resources.restart_recording
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration

private object TransportPaneTokens {
    val OuterPadding = 16.dp
    val SectionSpacing = 8.dp
    val FocusedDurationSpacing = 16.dp
    val CompactWaveformHeight = 56.dp
    val FocusedWaveformHeight = 160.dp
    val ActionButtonHeight = 56.dp
    val PauseButtonWidth = 56.dp
    val ActionHorizontalPadding = 12.dp
    val PrimaryIconSize = 24.dp
    val SecondaryIconSize = 28.dp
    val PrimaryLabelSpacing = 8.dp
    val RestartButtonSize = 48.dp
    val RestartButtonRadius = 8.dp
    val RestartIconSize = 20.dp
    val InputChipMinHeight = 48.dp
    val InputChipHorizontalPadding = 12.dp
    val InputChipVerticalPadding = 8.dp
    val InputChipIconSpacing = 8.dp
    val InputChipIconSize = 18.dp
    const val ACTION_PRESS_DAMPING_RATIO = 0.85f
    const val ACTION_PRESS_STIFFNESS = 500f
}

@Composable
internal fun ActiveRecordingTransportPane(
    audioLevels: List<Float>,
    recordingDuration: Duration,
    onRestart: () -> Unit,
    onPause: () -> Unit,
    onFinish: () -> Unit,
    isPaused: Boolean,
    inputSelection: MediaDeviceSelectionUiState?,
    onInputSelected: (String) -> Unit,
    waveformFocused: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = Color.Transparent,
        shape = RoundedCornerShape(topStart = LocalEditorCorners.current.cardRadius, topEnd = LocalEditorCorners.current.cardRadius),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(TransportPaneTokens.OuterPadding),
            verticalArrangement = Arrangement.spacedBy(TransportPaneTokens.SectionSpacing),
        ) {
            RecordingDockHeader(recordingDuration, isPaused, inputSelection, onInputSelected, onRestart, !waveformFocused)
            Surface(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (waveformFocused) Modifier.weight(1f) else Modifier.height(TransportPaneTokens.CompactWaveformHeight))
                        .testTag("recording_waveform"),
                shape = RoundedCornerShape(LocalEditorCorners.current.cardRadius),
                color = Color.Transparent,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = PresenceArrangement.spacedBy(TransportPaneTokens.FocusedDurationSpacing),
                    ) {
                        val waveformHeight =
                            if (waveformFocused) TransportPaneTokens.FocusedWaveformHeight else TransportPaneTokens.CompactWaveformHeight
                        RecordingWaveform(
                            levels = audioLevels,
                            isRecording = !isPaused,
                            focused = waveformFocused,
                            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).height(waveformHeight),
                        )
                        Presence(visible = waveformFocused) {
                            Text(
                                text = formatDuration(recordingDuration),
                                style =
                                    MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Normal,
                                    ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TransportPaneTokens.SectionSpacing),
            ) {
                RecordingActionSurface(
                    label = stringResource(if (isPaused) Res.string.recorder_bubble_resume else Res.string.recorder_bubble_pause),
                    icon = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    onClick = onPause,
                    primary = false,
                    modifier = Modifier.width(TransportPaneTokens.PauseButtonWidth),
                )
                RecordingActionSurface(
                    label = stringResource(Res.string.finish),
                    icon = Icons.Default.Check,
                    onClick = onFinish,
                    primary = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RecordingDockHeader(
    recordingDuration: Duration,
    isPaused: Boolean,
    inputSelection: MediaDeviceSelectionUiState?,
    onInputSelected: (String) -> Unit,
    onRestart: () -> Unit,
    showDuration: Boolean,
) {
    val selectableInputs =
        remember(inputSelection?.devices) {
            inputSelection
                ?.devices
                .orEmpty()
                .filter {
                    it.isAvailable && it.kind == MediaDeviceKind.AUDIO_INPUT && it.category != MediaDeviceCategory.SYSTEM_DEFAULT
                }.distinctBy { it.groupKey }
        }
    val canSwitch = inputSelection != null && inputSelection.isSelectionControllable && selectableInputs.size > 1
    Presence(visible = showDuration || canSwitch || isPaused) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = PresenceArrangement.spacedBy(TransportPaneTokens.SectionSpacing),
        ) {
            ContentSwap(
                targetState = inputSelection?.takeIf { canSwitch },
                modifier = Modifier.weight(1f),
                contentKey = { it != null },
            ) { selection ->
                if (selection != null) {
                    Box(Modifier.fillMaxWidth()) {
                        RecordingInputControl(selection, onInputSelected)
                    }
                } else {
                    Spacer(Modifier.fillMaxWidth())
                }
            }
            Presence(visible = showDuration, axis = PresenceAxis.Horizontal) {
                Text(
                    text = formatDuration(recordingDuration),
                    style =
                        MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Normal,
                        ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Presence(visible = isPaused, axis = PresenceAxis.Horizontal) {
                val restartDescription = stringResource(Res.string.restart_recording)
                Surface(
                    onClick = onRestart,
                    modifier =
                        Modifier.size(TransportPaneTokens.RestartButtonSize).semantics {
                            role = Role.Button
                            contentDescription = restartDescription
                        },
                    shape = RoundedCornerShape(TransportPaneTokens.RestartButtonRadius),
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Replay,
                            contentDescription = null,
                            modifier = Modifier.size(TransportPaneTokens.RestartIconSize),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordingInputControl(
    selection: MediaDeviceSelectionUiState,
    onInputSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pickerOpen by remember { mutableStateOf(false) }
    val inputLabel = selection.selectedDevice?.label?.asString() ?: stringResource(Res.string.microphone)
    Surface(
        onClick = { pickerOpen = true },
        modifier =
            modifier
                .heightIn(min = TransportPaneTokens.InputChipMinHeight)
                .testTag(MediaDeviceSelectorTags.chip("Microphone"))
                .buttonRole(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier =
                Modifier.padding(
                    horizontal = TransportPaneTokens.InputChipHorizontalPadding,
                    vertical = TransportPaneTokens.InputChipVerticalPadding,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TransportPaneTokens.InputChipIconSpacing),
        ) {
            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(TransportPaneTokens.InputChipIconSize))
            Text(
                inputLabel,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = stringResource(Res.string.change_microphone),
                modifier = Modifier.size(TransportPaneTokens.InputChipIconSize),
            )
        }
    }
    if (pickerOpen) {
        PlatformSheet(onDismissRequest = { pickerOpen = false }) {
            MediaDeviceSelectorSheet(
                selection = selection,
                title = stringResource(Res.string.microphone),
                onDeviceSelected = {
                    onInputSelected(it)
                    pickerOpen = false
                },
                onDismiss = { pickerOpen = false },
            )
        }
    }
}

@Composable
private fun RecordingActionSurface(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    primary: Boolean,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val restingCorner = LocalEditorCorners.current.controlRadius
    val corner by animateDpAsState(
        targetValue = if (pressed) restingCorner / 2 else restingCorner,
        animationSpec =
            spring(
                dampingRatio = TransportPaneTokens.ACTION_PRESS_DAMPING_RATIO,
                stiffness = TransportPaneTokens.ACTION_PRESS_STIFFNESS,
            ),
        label = "Recording action shape",
    )
    Surface(
        onClick = onClick,
        modifier =
            modifier.height(TransportPaneTokens.ActionButtonHeight).semantics {
                role = Role.Button
                if (!primary) contentDescription = label
            },
        shape = RoundedCornerShape(corner),
        interactionSource = interactionSource,
        color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = TransportPaneTokens.ActionHorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(if (primary) TransportPaneTokens.PrimaryIconSize else TransportPaneTokens.SecondaryIconSize),
            )
            Presence(visible = primary, axis = PresenceAxis.Horizontal) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(TransportPaneTokens.PrimaryLabelSpacing))
                    Text(label, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
