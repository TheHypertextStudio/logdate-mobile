@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.transcription.LiveTranscriptFrame
import app.logdate.client.media.audio.transcription.TranscriptTokenPhase
import app.logdate.feature.editor.ui.layout.LocalEditorCorners
import app.logdate.ui.common.buttonRole
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import kotlinx.coroutines.launch
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.hide_transcript
import logdate.client.feature.editor.generated.resources.jump_to_live_transcript
import logdate.client.feature.editor.generated.resources.listening
import logdate.client.feature.editor.generated.resources.show_transcript
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

private object TranscriptPaneTokens {
    val PinThreshold = 72.dp
    val ScrollFadeHeight = 24.dp
    val ScrollBottomClearance = 72.dp
    val HorizontalPadding = 16.dp
    val CollapsedVerticalPadding = 8.dp
    val ExpandedVerticalPadding = 16.dp
    val ErrorContentSpacing = 8.dp
    val NormalContentSpacing = 16.dp
    val ToggleButtonSize = 48.dp
    val JumpButtonMinHeight = 48.dp
    val JumpButtonOuterPadding = 4.dp
    val JumpButtonHorizontalPadding = 16.dp
    val JumpButtonVerticalPadding = 10.dp
    val JumpButtonIconSpacing = 6.dp
    val JumpButtonIconSize = 18.dp
    const val CLAUSE_HAPTIC_DEBOUNCE_MS = 1_200L
    const val EXPANDED_CHEVRON_DEGREES = 180f
}

@Composable
internal fun ActiveRecordingTranscriptPane(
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
    val pinThresholdPx = with(density) { TranscriptPaneTokens.PinThreshold.roundToPx() }
    val fadeHeightPx = with(density) { TranscriptPaneTokens.ScrollFadeHeight.toPx() }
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
    val previousSettledCount = remember { mutableLongStateOf(0L) }
    val lastHapticMs = remember { mutableLongStateOf(0L) }
    LaunchedEffect(settledClauseIds, isPaused) {
        val nextCount = settledClauseIds.size.toLong()
        if (!isPaused && nextCount > previousSettledCount.longValue) {
            val now = Clock.System.now().toEpochMilliseconds()
            if (now - lastHapticMs.longValue >= TranscriptPaneTokens.CLAUSE_HAPTIC_DEBOUNCE_MS) {
                lastHapticMs.longValue = now
                if (onClauseSettled != null) {
                    onClauseSettled()
                } else {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
        previousSettledCount.longValue = nextCount
    }

    LaunchedEffect(effectiveText, collapsed) {
        if (!collapsed && isPinnedToBottom && !scrollState.isScrollInProgress) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    val verticalPadding =
        if (collapsed) TranscriptPaneTokens.CollapsedVerticalPadding else TranscriptPaneTokens.ExpandedVerticalPadding
    val contentSpacing =
        if (transcriptionHasError) TranscriptPaneTokens.ErrorContentSpacing else TranscriptPaneTokens.NormalContentSpacing

    Surface(
        modifier = modifier.testTag("recording_transcript_surface"),
        shape = RoundedCornerShape(LocalEditorCorners.current.cardRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TranscriptPaneTokens.HorizontalPadding, vertical = verticalPadding),
            verticalArrangement = PresenceArrangement.spacedBy(contentSpacing),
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
                            Modifier.size(TranscriptPaneTokens.ToggleButtonSize).semantics {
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
                                modifier = Modifier.rotate(if (collapsed) 0f else TranscriptPaneTokens.EXPANDED_CHEVRON_DEGREES),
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
                                .padding(bottom = TranscriptPaneTokens.ScrollBottomClearance),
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
                        modifier = Modifier.align(Alignment.BottomEnd).padding(TranscriptPaneTokens.JumpButtonOuterPadding),
                    ) {
                        JumpToLivePill {
                            coroutineScope.launch {
                                scrollState.animateScrollTo(scrollState.maxValue)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JumpToLivePill(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.heightIn(min = TranscriptPaneTokens.JumpButtonMinHeight).testTag("jump_to_live_button").buttonRole(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier =
                Modifier.padding(
                    horizontal = TranscriptPaneTokens.JumpButtonHorizontalPadding,
                    vertical = TranscriptPaneTokens.JumpButtonVerticalPadding,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TranscriptPaneTokens.JumpButtonIconSpacing),
        ) {
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(TranscriptPaneTokens.JumpButtonIconSize))
            Text(stringResource(Res.string.jump_to_live_transcript), style = MaterialTheme.typography.labelLarge)
        }
    }
}
