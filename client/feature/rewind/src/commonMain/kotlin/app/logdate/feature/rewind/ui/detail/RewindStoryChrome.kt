@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.detail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.rewind.ui.InspectableRewindPanel
import app.logdate.feature.rewind.ui.PromptReplyState
import app.logdate.feature.rewind.ui.ReflectionPromptRewindPanelUiState
import app.logdate.feature.rewind.ui.RewindPanelUiState
import app.logdate.shared.model.RewindSurfaceTone
import app.logdate.ui.common.DropdownMenu
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.workspace.LocalWorkspacePlaybackInsets
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.close_rewind
import logdate.client.feature.rewind.generated.resources.delete_rewind
import logdate.client.feature.rewind.generated.resources.reflection_prompt_reply
import logdate.client.feature.rewind.generated.resources.reflection_prompt_reply_edit
import logdate.client.feature.rewind.generated.resources.rewind_chapters
import logdate.client.feature.rewind.generated.resources.rewind_finish
import logdate.client.feature.rewind.generated.resources.rewind_inspect_memory
import logdate.client.feature.rewind.generated.resources.rewind_more_actions
import logdate.client.feature.rewind.generated.resources.rewind_next_memory
import logdate.client.feature.rewind.generated.resources.rewind_pause_story
import logdate.client.feature.rewind.generated.resources.rewind_play_story
import logdate.client.feature.rewind.generated.resources.rewind_previous_memory
import logdate.client.feature.rewind.generated.resources.share_rewind_panel
import logdate.client.feature.rewind.generated.resources.share_rewind_stats
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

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
    isPlaying: Boolean,
    accentColor: Color,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPause: () -> Unit,
    onExit: () -> Unit,
    onMenuPauseChange: (Boolean) -> Unit,
    onTopChromeHeightChange: (Dp) -> Unit = {},
    onBottomChromeHeightChange: (Dp) -> Unit = {},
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
    val disabledInk by animateColorAsState(
        targetValue = if (isPaperSurface) Color(0x4D49303F) else Color(0x4DFFF3E6),
        animationSpec = tween(durationMillis = 320),
    )
    val buttonContainer by animateColorAsState(
        targetValue = if (isPaperSurface) Color(0x2049303F) else Color(0x8A1C1118),
        animationSpec = tween(durationMillis = 320),
    )
    val dockContainer by animateColorAsState(
        targetValue = if (isPaperSurface) Color(0xE8F3E3D2) else Color(0xC223151E),
        animationSpec = tween(durationMillis = 320),
    )
    val activeIndicatorColor by animateColorAsState(
        targetValue = if (isPaperSurface) Color(0xFF49303F) else accentColor.copy(alpha = 0.85f),
        animationSpec = tween(durationMillis = 320),
    )
    val inactiveIndicatorColor by animateColorAsState(
        targetValue = if (isPaperSurface) Color(0x3349303F) else Color(0x38FFF3E6),
        animationSpec = tween(durationMillis = 320),
    )

    val secondaryActions = buildSecondaryActions(activePanel, enabledActions, onPause, onStoryEvent)
    var menuExpanded by remember { mutableStateOf(false) }
    val chromeAlpha by animateFloatAsState(
        targetValue = if (isIdle && !menuExpanded && !isPlaying) 0.56f else 1f,
        animationSpec = tween(durationMillis = 350),
    )
    val density = LocalDensity.current

    Box(modifier = modifier.fillMaxSize().graphicsLayer { alpha = chromeAlpha }) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxWidth()
                    .onSizeChanged { onTopChromeHeightChange(with(density) { it.height.toDp() }) }
                    .windowInsetsPadding(
                        LocalWorkspacePlaybackInsets.current.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                        ),
                    ).padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            val useOverflow = secondaryActions.size > 1 && 48.dp * (secondaryActions.size + 1) > maxWidth
            LaunchedEffect(menuExpanded, useOverflow) {
                if (!useOverflow) menuExpanded = false
                onMenuPauseChange(menuExpanded && useOverflow)
            }
            DisposableEffect(Unit) { onDispose { onMenuPauseChange(false) } }

            Presence(
                visible = secondaryActions.isNotEmpty(),
                axis = PresenceAxis.None,
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    @StaticBranch(StaticBranchReason.LayoutStructure)
                    if (useOverflow) {
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(40.dp).background(buttonContainer, CircleShape),
                            ) {
                                Icon(PlatformIcons.more(), stringResource(Res.string.rewind_more_actions), tint = chromeInk)
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                secondaryActions.forEach { action ->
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
                        secondaryActions.forEach { action ->
                            IconButton(
                                onClick = action.onClick,
                                modifier = Modifier.size(40.dp).background(buttonContainer, CircleShape),
                            ) {
                                Icon(action.icon(), action.label, tint = chromeInk)
                            }
                        }
                    }
                }
            }
        }

        BoxWithConstraints(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { onBottomChromeHeightChange(with(density) { it.height.toDp() }) }
                    .windowInsetsPadding(
                        LocalWorkspacePlaybackInsets.current.only(
                            WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                        ),
                    ).padding(horizontal = 12.dp, vertical = 14.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val compactDock = maxWidth < 280.dp
            val actionSize = if (compactDock) 34.dp else 40.dp
            val dockSpacing = if (compactDock) 0.dp else 4.dp
            val dockHorizontalPadding = if (compactDock) 4.dp else 8.dp
            val chaptersEnabled = RewindStoryActionKind.CHAPTERS in enabledActions

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = PresenceArrangement.spacedBy(10.dp),
            ) {
                Presence(visible = totalPanels > 1, axis = PresenceAxis.None) {
                    StackPositionDots(
                        totalPanels = totalPanels,
                        currentPanelIndex = currentPanelIndex,
                        activeColor = activeIndicatorColor,
                        inactiveColor = inactiveIndicatorColor,
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = dockContainer,
                    shadowElevation = 10.dp,
                ) {
                    Row(
                        horizontalArrangement = PresenceArrangement.spacedBy(dockSpacing),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = dockHorizontalPadding, vertical = 4.dp),
                    ) {
                        val canGoPrevious = currentPanelIndex > 0
                        IconButton(
                            onClick = onPrevious,
                            enabled = canGoPrevious,
                            modifier = Modifier.size(actionSize),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = stringResource(Res.string.rewind_previous_memory),
                                tint = if (canGoPrevious) chromeInk else disabledInk,
                            )
                        }

                        IconButton(
                            onClick = onTogglePlayPause,
                            modifier =
                                Modifier
                                    .size(actionSize)
                                    .background(
                                        color = if (isPlaying) chromeInk.copy(alpha = 0.14f) else Color.Transparent,
                                        shape = CircleShape,
                                    ),
                        ) {
                            Icon(
                                painter = if (isPlaying) PlatformIcons.pause() else PlatformIcons.play(),
                                contentDescription =
                                    stringResource(
                                        if (isPlaying) Res.string.rewind_pause_story else Res.string.rewind_play_story,
                                    ),
                                tint = chromeInk,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        val isLastPanel = currentPanelIndex >= totalPanels - 1
                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.size(actionSize),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription =
                                    stringResource(
                                        if (isLastPanel) Res.string.rewind_finish else Res.string.rewind_next_memory,
                                    ),
                                tint = chromeInk,
                            )
                        }

                        Presence(visible = chaptersEnabled, axis = PresenceAxis.Horizontal) {
                            IconButton(
                                onClick = {
                                    onPause()
                                    onStoryEvent(RewindStoryEvent.OpenChapters)
                                },
                                modifier = Modifier.size(actionSize),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GridView,
                                    contentDescription = stringResource(Res.string.rewind_chapters),
                                    tint = chromeInk,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        IconButton(
                            onClick = onExit,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                painter = PlatformIcons.close(),
                                contentDescription = stringResource(Res.string.close_rewind),
                                tint = chromeInk,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun buildSecondaryActions(
    activePanel: RewindPanelUiState,
    enabledActions: Set<RewindStoryActionKind>,
    onPause: () -> Unit,
    onStoryEvent: (RewindStoryEvent) -> Unit,
): List<RewindChromeAction> {
    val actions = mutableListOf<RewindChromeAction>()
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
    return actions
}

private data class RewindChromeAction(
    val label: String,
    val icon: @Composable () -> Painter,
    val onClick: () -> Unit,
)

@Composable
private fun StackPositionDots(
    totalPanels: Int,
    currentPanelIndex: Int,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
) {
    val visibleIndices =
        remember(totalPanels, currentPanelIndex) {
            (0 until totalPanels).filter { totalPanels <= 11 || abs(it - currentPanelIndex) <= 5 }
        }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        visibleIndices.forEach { index ->
            val isCurrent = index == currentPanelIndex
            val dotWidth by animateDpAsState(targetValue = if (isCurrent) 20.dp else 5.dp)
            val dotColor = if (index <= currentPanelIndex) activeColor else inactiveColor
            Box(
                modifier =
                    Modifier
                        .width(dotWidth)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(dotColor),
            )
        }
    }
}
