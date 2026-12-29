@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.transcription.LiveTranscriptFrame
import app.logdate.client.media.audio.transcription.TranscriptTokenPhase
import app.logdate.client.media.device.MediaDeviceCategory
import app.logdate.client.media.device.MediaDeviceKind
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.client.text.asString
import app.logdate.feature.editor.ui.layout.LocalEditorCorners
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.common.buttonRole
import app.logdate.ui.media.MediaDeviceSelectorSheet
import app.logdate.ui.media.MediaDeviceSelectorTags
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformSheet
import app.logdate.ui.platform.rememberSystemReduceMotion
import kotlinx.coroutines.launch
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.change_microphone
import logdate.client.feature.editor.generated.resources.finish
import logdate.client.feature.editor.generated.resources.hide_transcript
import logdate.client.feature.editor.generated.resources.jump_to_live_transcript
import logdate.client.feature.editor.generated.resources.listening
import logdate.client.feature.editor.generated.resources.microphone
import logdate.client.feature.editor.generated.resources.recorder_bubble_pause
import logdate.client.feature.editor.generated.resources.recorder_bubble_paused
import logdate.client.feature.editor.generated.resources.recorder_bubble_recording
import logdate.client.feature.editor.generated.resources.recorder_bubble_resume
import logdate.client.feature.editor.generated.resources.restart_recording
import logdate.client.feature.editor.generated.resources.show_transcript
import logdate.client.feature.editor.generated.resources.transcript_status_listening
import logdate.client.feature.editor.generated.resources.transcription_improving
import logdate.client.feature.editor.generated.resources.transcription_ready
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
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
        minPaneHeight = 220.dp,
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
                        .padding(bottom = 8.dp),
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
            Column(
                modifier = Modifier.fillMaxSize(),
            ) {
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
                            .padding(bottom = 8.dp),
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

@Composable
private fun ActiveRecordingTranscriptPane(
    transcriptionText: String?,
    liveTranscriptFrame: LiveTranscriptFrame?,
    audioLevels: List<Float>,
    transcriptionIsFinal: Boolean,
    transcriptionIsRefining: Boolean,
    transcriptionHasError: Boolean,
    isPaused: Boolean,
    collapsed: Boolean,
    onToggleTranscript: () -> Unit,
    onClauseSettled: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val hapticFeedback = LocalHapticFeedback.current
    val pinThresholdPx = with(density) { 72.dp.roundToPx() }
    val fadeHeightPx = with(density) { 24.dp.toPx() }
    val isPinnedToBottom by remember(scrollState, pinThresholdPx) {
        derivedStateOf { scrollState.maxValue - scrollState.value <= pinThresholdPx }
    }
    val showJumpToLive by remember(scrollState, isPinnedToBottom) {
        derivedStateOf { scrollState.maxValue > 0 && !isPinnedToBottom }
    }

    val transcriptToggleDescription = stringResource(if (collapsed) Res.string.show_transcript else Res.string.hide_transcript)
    val effectiveText = liveTranscriptFrame?.plainText?.takeIf { it.isNotBlank() } ?: transcriptionText

    val settledClauseIds =
        remember(liveTranscriptFrame) {
            liveTranscriptFrame
                ?.clauses
                .orEmpty()
                .filter { it.phase == TranscriptTokenPhase.SETTLED }
                .map { it.clauseId }
                .toSet()
        }
    var previousSettledCount by remember { mutableLongStateOf(0L) }
    var lastHapticMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(settledClauseIds, isPaused) {
        val nextCount = settledClauseIds.size.toLong()
        if (!isPaused && nextCount > previousSettledCount && previousSettledCount >= 0L) {
            val now =
                kotlin.time.Clock.System
                    .now()
                    .toEpochMilliseconds()
            if (now - lastHapticMs >= 1_200L) {
                lastHapticMs = now
                if (onClauseSettled != null) {
                    onClauseSettled()
                } else {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
        previousSettledCount = nextCount
    }

    LaunchedEffect(effectiveText, collapsed) {
        if (!collapsed && isPinnedToBottom && !scrollState.isScrollInProgress) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Surface(
        modifier = modifier.testTag("recording_transcript_surface"),
        shape = RoundedCornerShape(LocalEditorCorners.current.cardRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (collapsed) 8.dp else 16.dp),
            verticalArrangement = PresenceArrangement.spacedBy(if (transcriptionHasError) 8.dp else 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    RecordingTranscriptStatus(
                        isPaused = isPaused,
                        isFinal = transcriptionIsFinal && !transcriptionHasError,
                        isRefining = transcriptionIsRefining && !transcriptionHasError,
                        hasTranscript = !effectiveText.isNullOrBlank() || transcriptionHasError,
                        audioLevel = if (isPaused) 0f else (audioLevels.lastOrNull() ?: 0f).coerceIn(0f, 1f),
                    )
                }
                Presence(visible = transcriptionHasError && !effectiveText.isNullOrBlank(), axis = PresenceAxis.Horizontal) {
                    Surface(
                        onClick = onToggleTranscript,
                        modifier =
                            Modifier.size(48.dp).semantics {
                                role = Role.Button
                                contentDescription = transcriptToggleDescription
                            },
                        shape = CircleShape,
                        color = Color.Transparent,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier.rotate(if (collapsed) 0f else 180f),
                            )
                        }
                    }
                }
            }
            Presence(visible = !collapsed, modifier = Modifier.weight(1f)) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    drawContent()
                                    if (scrollState.value > 0) {
                                        drawRect(
                                            brush =
                                                Brush.verticalGradient(
                                                    colors = listOf(Color.Transparent, Color.Black),
                                                    startY = 0f,
                                                    endY = fadeHeightPx,
                                                ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                }.verticalScroll(scrollState)
                                .padding(bottom = 72.dp),
                    ) {
                        ContentSwap(
                            targetState = effectiveText.takeUnless { it.isNullOrBlank() },
                            contentKey = { it != null },
                        ) { text ->
                            if (text != null) {
                                LiveTranscriptCanvas(
                                    text = text,
                                    liveFrame = liveTranscriptFrame,
                                    isRefining = transcriptionIsRefining,
                                    audioLevels = audioLevels,
                                    isRecording = !isPaused,
                                )
                            } else {
                                Presence(visible = !transcriptionHasError) {
                                    Text(
                                        text = stringResource(Res.string.listening),
                                        style = MaterialTheme.typography.displaySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    Presence(
                        visible = showJumpToLive,
                        axis = PresenceAxis.None,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
                    ) {
                        Surface(
                            onClick = {
                                coroutineScope.launch {
                                    scrollState.animateScrollTo(scrollState.maxValue)
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("jump_to_live_button").buttonRole(),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(stringResource(Res.string.jump_to_live_transcript), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveRecordingTransportPane(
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
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RecordingDockHeader(recordingDuration, isPaused, inputSelection, onInputSelected, onRestart, !waveformFocused)
            Surface(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (waveformFocused) Modifier.weight(1f) else Modifier.height(56.dp))
                        .testTag("recording_waveform"),
                shape = RoundedCornerShape(LocalEditorCorners.current.cardRadius),
                color = Color.Transparent,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = PresenceArrangement.spacedBy(16.dp),
                    ) {
                        RecordingWaveform(
                            levels = audioLevels,
                            isRecording = !isPaused,
                            focused = waveformFocused,
                            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).height(if (waveformFocused) 160.dp else 56.dp),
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
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RecordingActionSurface(
                    label = stringResource(if (isPaused) Res.string.recorder_bubble_resume else Res.string.recorder_bubble_pause),
                    icon = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    onClick = onPause,
                    primary = false,
                    modifier = Modifier.width(56.dp),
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
            horizontalArrangement = PresenceArrangement.spacedBy(8.dp),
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
                        Modifier.size(48.dp).semantics {
                            role = Role.Button
                            contentDescription = restartDescription
                        },
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(20.dp))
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
        modifier = modifier.heightIn(min = 48.dp).testTag(MediaDeviceSelectorTags.chip("Microphone")).buttonRole(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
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
                modifier = Modifier.size(18.dp),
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
        animationSpec = spring(dampingRatio = .85f, stiffness = 500f),
        label = "Recording action shape",
    )
    Surface(
        onClick = onClick,
        modifier =
            modifier.height(56.dp).semantics {
                role = Role.Button
                if (!primary) contentDescription = label
            },
        shape = RoundedCornerShape(corner),
        interactionSource = interactionSource,
        color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(if (primary) 24.dp else 28.dp))
            Presence(visible = primary, axis = PresenceAxis.Horizontal) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(8.dp))
                    Text(label, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun RecordingTranscriptStatus(
    isPaused: Boolean,
    isFinal: Boolean,
    isRefining: Boolean,
    hasTranscript: Boolean,
    audioLevel: Float,
) {
    val label =
        when {
            isPaused -> stringResource(Res.string.recorder_bubble_paused)
            isRefining -> stringResource(Res.string.transcription_improving)
            isFinal -> stringResource(Res.string.transcription_ready)
            hasTranscript -> stringResource(Res.string.recorder_bubble_recording)
            else -> stringResource(Res.string.transcript_status_listening)
        }
    val labelColor = if (isRefining && !isPaused) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        ExpressiveTranscriptStatusMark(
            isPaused = isPaused,
            isFinal = isFinal,
            isRefining = isRefining,
            audioLevel = audioLevel,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = labelColor,
        )
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun ExpressiveTranscriptStatusMark(
    isPaused: Boolean,
    isFinal: Boolean,
    isRefining: Boolean,
    audioLevel: Float,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by rememberSystemReduceMotion()
    val motion = MaterialTheme.motionScheme
    val isActive = !isPaused && !isFinal
    val activeFraction by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "Status shape active",
    )
    val voiceScale by animateFloatAsState(
        targetValue = if (isActive && !reduceMotion) 1f + 0.16f * audioLevel.coerceIn(0f, 1f) else 1f,
        animationSpec = motion.fastSpatialSpec(),
        label = "Status shape voice scale",
    )
    val containerColor by animateColorAsState(
        targetValue =
            when {
                isPaused -> MaterialTheme.colorScheme.surfaceContainerHighest
                isRefining -> MaterialTheme.colorScheme.tertiaryContainer
                else -> MaterialTheme.colorScheme.primaryContainer
            },
        animationSpec = motion.fastEffectsSpec(),
        label = "Status shape container",
    )
    val coreColor by animateColorAsState(
        targetValue =
            when {
                isPaused -> MaterialTheme.colorScheme.outline
                isRefining -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.primary
            },
        animationSpec = motion.fastEffectsSpec(),
        label = "Status shape core",
    )
    val transition = rememberInfiniteTransition(label = "transcript_status_morph")
    val morphCycle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 3_600, easing = LinearEasing)),
        label = "Status morph cycle",
    )
    val morphT = if (reduceMotion) 0f else morphCycle * 3f
    val rotationRad = if (reduceMotion) 0f else morphCycle * 2f * PI.toFloat()

    Canvas(modifier = modifier.size(20.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawExpressivePolarPolygon(cx, cy, 8.2.dp.toPx() * voiceScale, morphT, activeFraction, rotationRad, containerColor)
        drawExpressivePolarPolygon(cx, cy, 4.1.dp.toPx() * voiceScale, morphT + 0.65f, activeFraction, -rotationRad, coreColor)
    }
}

private fun DrawScope.drawExpressivePolarPolygon(
    cx: Float,
    cy: Float,
    baseRadius: Float,
    morphT: Float,
    lobeStrength: Float,
    rotationRad: Float,
    color: Color,
) {
    val stage = ((morphT % 3f) + 3f) % 3f
    val lobesA =
        when {
            stage < 1f -> 4f
            stage < 2f -> 9f
            else -> 6f
        }
    val lobesB =
        when {
            stage < 1f -> 9f
            stage < 2f -> 6f
            else -> 4f
        }
    val ampA =
        when {
            stage < 1f -> 0.21f
            stage < 2f -> 0.10f
            else -> 0.15f
        }
    val ampB =
        when {
            stage < 1f -> 0.10f
            stage < 2f -> 0.15f
            else -> 0.21f
        }
    val frac = stage - stage.toInt()
    val smooth = frac * frac * (3f - 2f * frac)
    val steps = 56
    val path = Path()
    for (i in 0..steps) {
        val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
        val waveA = 1f + ampA * lobeStrength * cos(lobesA * theta)
        val waveB = 1f + ampB * lobeStrength * cos(lobesB * theta)
        val radius = baseRadius * (waveA * (1f - smooth) + waveB * smooth)
        val angle = theta + rotationRad
        val px = cx + cos(angle) * radius
        val py = cy + sin(angle) * radius
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    path.close()
    drawPath(path = path, color = color)
}

/** Formats [duration] as MM:SS, the elapsed-time format every recording surface uses. */
internal fun formatDuration(duration: Duration): String {
    val totalSeconds = duration.inWholeSeconds
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60

    val minutesStr = minutes.toString().padStart(2, '0')
    val secondsStr = if (seconds < 10) "0$seconds" else "$seconds"

    return "$minutesStr:$secondsStr"
}
