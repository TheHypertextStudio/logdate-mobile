@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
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
import app.logdate.ui.common.buttonRole
import app.logdate.ui.common.fadingEdges
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import kotlinx.coroutines.launch
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.hide_transcript
import logdate.client.feature.editor.generated.resources.jump_to_live_transcript
import logdate.client.feature.editor.generated.resources.show_transcript
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

private object TranscriptPaneTokens {
    val PinThreshold = 72.dp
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

/**
 * The words heard so far.
 *
 * They stay scrolled to the newest until someone scrolls back to read, and then offer to jump to it.
 */
@Composable
internal fun RecordedWords(
    text: String,
    liveFrame: LiveTranscriptFrame?,
    isRefining: Boolean,
    isPaused: Boolean,
    onClauseSettled: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val isReadingBack = rememberIsReadingBack(scrollState)
    SettledClauseHaptics(liveFrame, isPaused, onClauseSettled)
    LaunchedEffect(scrollState.maxValue, isReadingBack) {
        if (!isReadingBack) scrollState.animateScrollTo(scrollState.maxValue)
    }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().fadingEdges(scrollState).verticalScroll(scrollState)) {
            LiveTranscriptCanvas(text = text, liveFrame = liveFrame, isRefining = isRefining, isRecording = !isPaused)
        }
        Presence(
            visible = isReadingBack,
            axis = PresenceAxis.None,
            modifier = Modifier.align(Alignment.BottomEnd).padding(TranscriptPaneTokens.JumpButtonOuterPadding),
        ) {
            JumpToLivePill { coroutineScope.launch { scrollState.animateScrollTo(scrollState.maxValue) } }
        }
    }
}

/** True from when someone scrolls away from the newest words until they are back at them. */
@Composable
private fun rememberIsReadingBack(scrollState: ScrollState): Boolean {
    val nearPx = with(LocalDensity.current) { TranscriptPaneTokens.PinThreshold.roundToPx() }
    var isReadingBack by remember(scrollState) { mutableStateOf(false) }
    LaunchedEffect(scrollState, nearPx) {
        snapshotFlow { scrollState.maxValue - scrollState.value > nearPx }.collect { isFar ->
            // New words also leave the page short of the end. Only scrolling back stops following them.
            isReadingBack = isFar && (isReadingBack || scrollState.lastScrolledBackward)
        }
    }
    return isReadingBack
}

/** One small tick when a phrase settles into its final words, and never two close together. */
@Composable
private fun SettledClauseHaptics(
    liveFrame: LiveTranscriptFrame?,
    isPaused: Boolean,
    onClauseSettled: (() -> Unit)?,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val settledCount = liveFrame?.clauses.orEmpty().count { it.phase == TranscriptTokenPhase.SETTLED }
    val previousCount = remember { mutableIntStateOf(0) }
    val lastTickMs = remember { mutableLongStateOf(0L) }
    LaunchedEffect(settledCount, isPaused) {
        val now = Clock.System.now().toEpochMilliseconds()
        val isNew = !isPaused && settledCount > previousCount.intValue
        if (isNew && now - lastTickMs.longValue >= TranscriptPaneTokens.CLAUSE_HAPTIC_DEBOUNCE_MS) {
            lastTickMs.longValue = now
            if (onClauseSettled != null) {
                onClauseSettled()
            } else {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        previousCount.intValue = settledCount
    }
}

/** Shows or hides the words that were caught before transcription failed. */
@Composable
internal fun TranscriptToggle(
    collapsed: Boolean,
    onClick: () -> Unit,
) {
    val description = stringResource(if (collapsed) Res.string.show_transcript else Res.string.hide_transcript)
    Surface(
        onClick = onClick,
        modifier =
            Modifier.size(TranscriptPaneTokens.ToggleButtonSize).semantics {
                role = Role.Button
                contentDescription = description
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
