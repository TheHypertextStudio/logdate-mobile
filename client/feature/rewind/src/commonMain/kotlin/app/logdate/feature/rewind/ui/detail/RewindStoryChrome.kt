@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.detail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.logdate.feature.rewind.ui.InspectableRewindPanel
import app.logdate.feature.rewind.ui.PromptReplyState
import app.logdate.feature.rewind.ui.ReflectionPromptRewindPanelUiState
import app.logdate.feature.rewind.ui.RewindPanelUiState
import app.logdate.shared.model.RewindSurfaceTone
import app.logdate.ui.common.DropdownMenu
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformIcons
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.close_rewind
import logdate.client.feature.rewind.generated.resources.delete_rewind
import logdate.client.feature.rewind.generated.resources.reflection_prompt_reply
import logdate.client.feature.rewind.generated.resources.reflection_prompt_reply_edit
import logdate.client.feature.rewind.generated.resources.rewind_chapters
import logdate.client.feature.rewind.generated.resources.rewind_inspect_memory
import logdate.client.feature.rewind.generated.resources.rewind_more_actions
import logdate.client.feature.rewind.generated.resources.share_rewind_panel
import logdate.client.feature.rewind.generated.resources.share_rewind_stats
import org.jetbrains.compose.resources.stringResource

enum class RewindStoryActionKind {
    CHAPTERS,
    INSPECT_MEMORY,
    REPLY_TO_PROMPT,
    SHARE_STATS,
    SHARE_PANEL,
    DELETE_REWIND,
}

sealed interface RewindStoryEvent {
    data object OpenChapters : RewindStoryEvent

    data class InspectPanel(
        val panel: InspectableRewindPanel,
    ) : RewindStoryEvent

    data class ReplyToPrompt(
        val panel: ReflectionPromptRewindPanelUiState,
    ) : RewindStoryEvent

    data object ShareStats : RewindStoryEvent

    data class SharePanel(
        val panel: RewindPanelUiState,
    ) : RewindStoryEvent

    data object DeleteRewind : RewindStoryEvent
}

@Composable
internal fun RewindStoryChrome(
    activePanel: RewindPanelUiState,
    totalPanels: Int,
    currentPanelIndex: Int,
    currentPanelProgress: Float,
    accentColor: Color,
    onPause: () -> Unit,
    onExit: () -> Unit,
    onMenuPauseChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isIdle: Boolean = false,
    enabledActions: Set<RewindStoryActionKind> = emptySet(),
    onStoryEvent: (RewindStoryEvent) -> Unit = {},
) {
    val isPaperSurface = activePanel.surfaceTone == RewindSurfaceTone.PAPER
    val chromeInk by animateColorAsState(
        targetValue = if (isPaperSurface) Color(0xFF49303F) else Color(0xFFFFF3E6),
        animationSpec = tween(durationMillis = 320),
    )
    val buttonContainer by animateColorAsState(
        targetValue = if (isPaperSurface) Color(0x1849303F) else Color(0x7A1C1118),
        animationSpec = tween(durationMillis = 320),
    )
    val progressFill by animateColorAsState(
        targetValue = if (isPaperSurface) Color(0xFF49303F) else accentColor,
        animationSpec = tween(durationMillis = 320),
    )
    val progressTrack by animateColorAsState(
        targetValue = if (isPaperSurface) Color(0x2E49303F) else Color(0x45FFF3E6),
        animationSpec = tween(durationMillis = 320),
    )

    val actions = mutableListOf<RewindChromeAction>()
    if (RewindStoryActionKind.CHAPTERS in enabledActions) {
        val chaptersPainter = rememberVectorPainter(Icons.Rounded.GridView)
        actions +=
            RewindChromeAction(stringResource(Res.string.rewind_chapters), { chaptersPainter }) {
                onPause()
                onStoryEvent(RewindStoryEvent.OpenChapters)
            }
    }
    if (RewindStoryActionKind.INSPECT_MEMORY in enabledActions && activePanel is InspectableRewindPanel) {
        actions +=
            RewindChromeAction(stringResource(Res.string.rewind_inspect_memory), { PlatformIcons.info() }) {
                onPause()
                onStoryEvent(RewindStoryEvent.InspectPanel(activePanel))
            }
    }
    if (
        RewindStoryActionKind.REPLY_TO_PROMPT in enabledActions &&
        activePanel is ReflectionPromptRewindPanelUiState &&
        activePanel.replyState != PromptReplyState.Disabled
    ) {
        actions +=
            RewindChromeAction(
                stringResource(
                    if (activePanel.replyState is PromptReplyState.Answered) {
                        Res.string.reflection_prompt_reply_edit
                    } else {
                        Res.string.reflection_prompt_reply
                    },
                ),
                { PlatformIcons.reply() },
            ) {
                onPause()
                onStoryEvent(RewindStoryEvent.ReplyToPrompt(activePanel))
            }
    }
    if (RewindStoryActionKind.SHARE_STATS in enabledActions) {
        actions +=
            RewindChromeAction(stringResource(Res.string.share_rewind_stats), { PlatformIcons.photoLibrary() }) {
                onPause()
                onStoryEvent(RewindStoryEvent.ShareStats)
            }
    }
    if (RewindStoryActionKind.SHARE_PANEL in enabledActions) {
        actions +=
            RewindChromeAction(stringResource(Res.string.share_rewind_panel), { PlatformIcons.share() }) {
                onPause()
                onStoryEvent(RewindStoryEvent.SharePanel(activePanel))
            }
    }
    if (RewindStoryActionKind.DELETE_REWIND in enabledActions) {
        actions +=
            RewindChromeAction(stringResource(Res.string.delete_rewind), { PlatformIcons.delete() }) {
                onPause()
                onStoryEvent(RewindStoryEvent.DeleteRewind)
            }
    }
    BoxWithConstraints(modifier = modifier) {
        val useOverflow = actions.isNotEmpty() && 48.dp * (actions.size + 1) > maxWidth
        var menuExpanded by remember { mutableStateOf(false) }
        val chromeAlpha by animateFloatAsState(
            targetValue = if (isIdle && !menuExpanded) 0.36f else 1f,
            animationSpec = tween(durationMillis = 350),
        )
        LaunchedEffect(menuExpanded, useOverflow) {
            if (!useOverflow) menuExpanded = false
            onMenuPauseChange(menuExpanded && useOverflow)
        }
        DisposableEffect(Unit) { onDispose { onMenuPauseChange(false) } }
        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = chromeAlpha }) {
            StoryProgressIndicators(
                totalPanels = totalPanels,
                currentPanelIndex = currentPanelIndex,
                currentPanelProgress = currentPanelProgress,
                color = progressFill,
                trackColor = progressTrack,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (useOverflow) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(48.dp).background(buttonContainer, CircleShape),
                        ) {
                            Icon(PlatformIcons.more(), stringResource(Res.string.rewind_more_actions), tint = chromeInk)
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            actions.forEach { action ->
                                DropdownMenuItem(
                                    text = { Text(action.label) },
                                    leadingIcon = { Icon(action.icon(), contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        action.onClick()
                                    },
                                )
                            }
                        }
                    }
                } else {
                    actions.forEach { action ->
                        IconButton(
                            onClick = action.onClick,
                            modifier = Modifier.size(48.dp).background(buttonContainer, CircleShape),
                        ) {
                            Icon(action.icon(), action.label, tint = chromeInk)
                        }
                    }
                }
                IconButton(onClick = onExit, modifier = Modifier.size(48.dp).background(buttonContainer, CircleShape)) {
                    Icon(PlatformIcons.close(), stringResource(Res.string.close_rewind), tint = chromeInk)
                }
            }
        }
    }
}

private data class RewindChromeAction(
    val label: String,
    val icon: @Composable () -> Painter,
    val onClick: () -> Unit,
)

@Composable
private fun StoryProgressIndicators(
    totalPanels: Int,
    currentPanelIndex: Int,
    currentPanelProgress: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.testTag("rewind-story-progress"),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        repeat(totalPanels) { index ->
            val progress =
                when {
                    index < currentPanelIndex -> 1f
                    index == currentPanelIndex -> currentPanelProgress
                    else -> 0f
                }

            LinearProgressIndicator(
                progress = { progress },
                modifier =
                    Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(1.5.dp)),
                color = color,
                trackColor = trackColor,
            )
        }
    }
}
