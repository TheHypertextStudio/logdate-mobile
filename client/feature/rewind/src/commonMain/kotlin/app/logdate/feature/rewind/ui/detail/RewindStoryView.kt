@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.logdate.feature.rewind.ui.detail

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.logdate.feature.rewind.ui.AudioNoteRewindPanelUiState
import app.logdate.feature.rewind.ui.ImageRewindPanelUiState
import app.logdate.feature.rewind.ui.InspectableRewindPanel
import app.logdate.feature.rewind.ui.RewindPanelUiState
import app.logdate.feature.rewind.ui.TextNoteRewindPanelUiState
import app.logdate.shared.model.RewindSurfaceTone
import app.logdate.ui.platform.PlatformPredictiveBackHandler
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.workspace.LocalWorkspacePlaybackInsets
import app.logdate.ui.workspace.WorkspacePlaybackLayout
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.rewind_memory_fallback_label
import org.jetbrains.compose.resources.stringResource

/**
 * Spatial, object-oriented viewer for a Rewind story.
 *
 * Presents the active memory card (`depth = 0`) in the foreground with up to two peeking
 * neighbor cards (`depth = 1, 2`) arranged behind it via [RewindStackPlacement]. Users can
 * drag the foreground card to dismiss forward/backward, tap a peeking rear card to promote
 * it directly, tap card sides or use keyboard arrows, or toggle opt-in auto-playback from
 * the bottom dock.
 */
sealed interface PanelJumpRequest {
    data object None : PanelJumpRequest

    data class To(
        val index: Int,
        val nonce: Int,
    ) : PanelJumpRequest
}

@Composable
fun RewindStoryView(
    panels: List<RewindPanelUiState>,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    isFirstView: Boolean = false,
    onFirstViewConsumed: () -> Unit = {},
    restartKey: Int = 0,
    externalPause: Boolean = false,
    autoAdvanceDelayMs: Long = 5000L,
    accentColor: Color = Color.White,
    jumpRequest: PanelJumpRequest = PanelJumpRequest.None,
    onCurrentIndexChange: (Int) -> Unit = {},
    onComplete: () -> Unit = onExit,
    enabledActions: Set<RewindStoryActionKind> = emptySet(),
    onStoryEvent: (RewindStoryEvent) -> Unit = {},
    content: @Composable (panel: RewindPanelUiState) -> Unit,
) {
    // Nothing to show: leave. This shows nothing itself, so there is no presence to animate.
    LaunchedEffect(panels.isEmpty()) {
        if (panels.isEmpty()) onExit()
    }
    if (panels.isEmpty()) return

    val initialPanelIndex = LocalRewindInitialPanelIndex.current.coerceIn(0, panels.lastIndex)
    var currentPanelIndex by rememberSaveable { mutableIntStateOf(initialPanelIndex) }
    val safePanelIndex = currentPanelIndex.coerceIn(0, panels.lastIndex)
    if (safePanelIndex != currentPanelIndex) {
        currentPanelIndex = safePanelIndex
    }

    // Auto-advance is opt-in through the bottom dock Play/Pause button (or Spacebar).
    var isPlaying by remember { mutableStateOf(false) }
    var isPressPaused by remember { mutableStateOf(false) }
    var actionMenuOpen by remember { mutableStateOf(false) }
    var isChromeIdle by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var topChromeHeight by remember { mutableStateOf(0.dp) }
    var bottomChromeHeight by remember { mutableStateOf(0.dp) }
    val reduceMotion by rememberSystemReduceMotion()
    val gestureState = rememberRewindStackGestureState()

    LaunchedEffect(safePanelIndex) {
        onCurrentIndexChange(safePanelIndex)
        gestureState.activate(panelStableId(safePanelIndex, panels[safePanelIndex]))
    }

    LaunchedEffect(jumpRequest) {
        if (jumpRequest is PanelJumpRequest.To && jumpRequest.nonce > 0 && jumpRequest.index in panels.indices) {
            isPlaying = false
            currentPanelIndex = jumpRequest.index
            interactionTick++
        }
    }

    LaunchedEffect(interactionTick, isPlaying, isPressPaused, actionMenuOpen, externalPause) {
        isChromeIdle = false
        if (!isPressPaused && !actionMenuOpen && !externalPause) {
            delay(2800)
            isChromeIdle = true
        }
    }

    // Predictive back drives this screen's dismissal: [dismissProgress] tracks the live
    // gesture (0f = fully open, 1f = fully dismissed) and only the story stack translates
    // off the bottom of the screen — the backdrop stays put and dims.
    var storyContainerHeight by remember { mutableIntStateOf(1) }
    val dismissProgress = remember { Animatable(0f) }

    PlatformPredictiveBackHandler(
        enabled = !externalPause,
        onProgress = { fraction -> scope.launch { dismissProgress.snapTo(fraction) } },
        onBack = {
            scope.launch { dismissProgress.snapTo(1f) }
            onExit()
        },
        onCancel = {
            scope.launch {
                if (reduceMotion) {
                    dismissProgress.snapTo(0f)
                } else {
                    dismissProgress.animateTo(0f, tween(300, easing = FastOutSlowInEasing))
                }
            }
        },
    )

    // Reveal foreground controls without scaling the scene or exposing its backing surface.
    val entranceAlpha = remember { Animatable(if (isFirstView && !reduceMotion) 0f else 1f) }

    LaunchedEffect(isFirstView, reduceMotion) {
        if (isFirstView) {
            if (reduceMotion) {
                entranceAlpha.snapTo(1f)
                onFirstViewConsumed()
                return@LaunchedEffect
            }
            entranceAlpha.animateTo(1f, tween(200))
            onFirstViewConsumed()
        }
    }

    // Watch-again: reset to the first panel when the host bumps restartKey.
    LaunchedEffect(restartKey) {
        if (restartKey > 0) {
            isPlaying = false
            gestureState.reset()
            currentPanelIndex = 0
        }
    }

    val effectivelyPaused = !isPlaying || isPressPaused || actionMenuOpen || externalPause || reduceMotion

    LaunchedEffect(safePanelIndex, effectivelyPaused) {
        if (effectivelyPaused) return@LaunchedEffect
        if (isFirstView && safePanelIndex == 0) {
            delay(500)
        }
        delay(autoAdvanceDelayMs)
        if (safePanelIndex < panels.size - 1) {
            currentPanelIndex++
        } else {
            isPlaying = false
            onComplete()
        }
    }

    fun goToPreviousPanel() {
        interactionTick++
        if (currentPanelIndex > 0) {
            currentPanelIndex--
        }
    }

    fun goToNextPanel() {
        interactionTick++
        if (currentPanelIndex < panels.size - 1) {
            currentPanelIndex++
        } else {
            isPlaying = false
            onComplete()
        }
    }

    fun promotePanel(targetIndex: Int) {
        if (targetIndex !in panels.indices) return
        interactionTick++
        isPlaying = false
        gestureState.activate(panelStableId(targetIndex, panels[targetIndex]))
        currentPanelIndex = targetIndex
    }

    val isPaperStage = panels[safePanelIndex].surfaceTone == RewindSurfaceTone.PAPER
    val stageBackgroundColor by animateColorAsState(
        targetValue = if (isPaperStage) Color(0xFFEFE1D2) else Color(0xFF180E14),
        animationSpec = tween(durationMillis = if (reduceMotion) 120 else 420),
    )
    val stageGlowColor by animateColorAsState(
        targetValue = if (isPaperStage) Color(0xFFD6B99E).copy(alpha = 0.45f) else accentColor.copy(alpha = 0.14f),
        animationSpec = tween(durationMillis = if (reduceMotion) 120 else 420),
    )

    Box(
        modifier =
            modifier
                .onSizeChanged { storyContainerHeight = it.height.coerceAtLeast(1) }
                .graphicsLayer {
                    // Keep the scene backing fixed while its content carries dismiss motion.
                    alpha = 1f - easeDismiss(dismissProgress.value)
                }.background(stageBackgroundColor)
                .drawBehind {
                    drawRect(
                        brush =
                            Brush.radialGradient(
                                colors = listOf(stageGlowColor, Color.Transparent),
                                center = Offset(size.width * 0.72f, size.height * 0.28f),
                                radius = maxOf(size.width, size.height) * 0.75f,
                            ),
                    )
                }.onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown || externalPause) {
                        false
                    } else {
                        interactionTick++
                        when (keyEvent.key) {
                            Key.DirectionRight -> {
                                goToNextPanel()
                                true
                            }

                            Key.DirectionLeft -> {
                                goToPreviousPanel()
                                true
                            }

                            Key.Spacebar -> {
                                isPlaying = !isPlaying
                                true
                            }

                            Key.G -> {
                                if (RewindStoryActionKind.CHAPTERS in enabledActions) {
                                    isPlaying = false
                                    onStoryEvent(RewindStoryEvent.OpenChapters)
                                    true
                                } else {
                                    false
                                }
                            }

                            Key.Enter -> {
                                val panel = panels[safePanelIndex]
                                if (RewindStoryActionKind.INSPECT_MEMORY in enabledActions && panel is InspectableRewindPanel) {
                                    isPlaying = false
                                    onStoryEvent(RewindStoryEvent.InspectPanel(panel))
                                    true
                                } else {
                                    false
                                }
                            }

                            Key.Escape -> {
                                onExit()
                                true
                            }

                            else -> {
                                false
                            }
                        }
                    }
                },
    ) {
        WorkspacePlaybackLayout(
            focus = {
                RewindSystemBars()
                val safeInsets = LocalWorkspacePlaybackInsets.current
                val layoutDirection = LocalLayoutDirection.current
                val safePadding = safeInsets.only(WindowInsetsSides.Vertical + WindowInsetsSides.Horizontal).asPaddingValues()
                val safeStart = safePadding.calculateStartPadding(layoutDirection)
                val safeEnd = safePadding.calculateEndPadding(layoutDirection)
                val safeTop = safePadding.calculateTopPadding()
                val safeBottom = safePadding.calculateBottomPadding()

                val topClearance = maxOf(safeTop + 48.dp, topChromeHeight + 4.dp)
                val bottomClearance = maxOf(safeBottom + 78.dp, bottomChromeHeight + 4.dp)

                CompositionLocalProvider(LocalRewindChromeHeight provides topChromeHeight) {
                    BoxWithConstraints(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .testTag("rewind-story-focus")
                                .padding(start = safeStart, end = safeEnd, top = topClearance, bottom = bottomClearance)
                                .graphicsLayer {
                                    val eased = easeDismiss(dismissProgress.value)
                                    translationY = if (reduceMotion) 0f else eased * storyContainerHeight
                                    val scale = if (reduceMotion) 1f else 1f - eased * DISMISS_CARD_MAX_SCALE_DOWN
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = 1f - eased * DISMISS_CARD_MAX_FADE
                                },
                        contentAlignment = Alignment.Center,
                    ) {
                        val availableWidth = maxWidth.coerceAtLeast(120.dp)
                        val availableHeight = maxHeight.coerceAtLeast(160.dp)
                        val focusHeight = availableHeight + topClearance + bottomClearance
                        val cardWidth =
                            when {
                                availableWidth >= 840.dp -> minOf(availableWidth * 0.76f, RewindMediaMaxWidth)
                                availableWidth >= 520.dp -> minOf(availableWidth - 48.dp, RewindMediaMaxWidth)
                                else -> (availableWidth - 40.dp).coerceAtLeast(minOf(availableWidth - 16.dp, 260.dp))
                            }
                        val cardHeight =
                            minOf(availableHeight * 0.90f, focusHeight * 0.78f, 600.dp)
                                .coerceAtLeast(minOf(availableHeight, 220.dp))
                        val cardSizeDp = Size(cardWidth.value, cardHeight.value)

                        val frontPanel = panels[safePanelIndex]
                        val frontId = panelStableId(safePanelIndex, frontPanel)
                        val visibleIndices =
                            remember(safePanelIndex, panels.size) {
                                (safePanelIndex..minOf(panels.lastIndex, safePanelIndex + 2)).toList()
                            }
                        val sharedScope = LocalRewindSharedTransitionScope.current
                        val visibilityScope = LocalRewindAnimatedVisibilityScope.current

                        visibleIndices.asReversed().forEach { panelIndex ->
                            key(panelIndex) {
                                val depth = panelIndex - safePanelIndex
                                val panel = panels[panelIndex]
                                val cardId = panelStableId(panelIndex, panel)
                                val targetScale = RewindStackPlacement.scale(depth)
                                val restingOffsetDp =
                                    RewindStackPlacement.offset(
                                        frontId = frontId,
                                        depth = depth,
                                        front = cardSizeDp,
                                        card = cardSizeDp,
                                        scale = targetScale,
                                    )
                                val gestureOffsetDp = gestureState.offset(cardId)
                                val isDraggingThis = gestureState.draggingId == cardId
                                val targetOffsetX = restingOffsetDp.x + gestureOffsetDp.x
                                val targetOffsetY = restingOffsetDp.y + gestureOffsetDp.y

                                val handoff =
                                    if (depth == 1) {
                                        gestureState.progress(
                                            cardWidth = cardSizeDp.width,
                                            isFront = gestureState.draggingId == frontId,
                                        )
                                    } else {
                                        0f
                                    }
                                val clarity = if (depth == 0 || isDraggingThis) 1f else handoff
                                val targetAlpha =
                                    when (depth) {
                                        0 -> 1f
                                        1 -> 0.64f + 0.36f * clarity
                                        else -> 0.44f + 0.56f * clarity
                                    }

                                val animScale by animateFloatAsState(
                                    targetValue = if (isDraggingThis) targetScale * 1.012f else targetScale,
                                    animationSpec = stackAnimationSpec(reduceMotion, isDraggingThis),
                                )
                                val animOffsetX by animateFloatAsState(
                                    targetValue = targetOffsetX,
                                    animationSpec = stackAnimationSpec(reduceMotion, isDraggingThis),
                                )
                                val animOffsetY by animateFloatAsState(
                                    targetValue = targetOffsetY,
                                    animationSpec = stackAnimationSpec(reduceMotion, isDraggingThis),
                                )
                                val animAlpha by animateFloatAsState(
                                    targetValue = targetAlpha,
                                    animationSpec = stackAnimationSpec(reduceMotion, isDraggingThis),
                                )

                                val isCardPaper = panel.surfaceTone == RewindSurfaceTone.PAPER
                                val isSelfFramedMemory =
                                    panel is ImageRewindPanelUiState ||
                                        panel is TextNoteRewindPanelUiState ||
                                        panel is AudioNoteRewindPanelUiState
                                val isCaptionedPrint = panel is ImageRewindPanelUiState && panel.caption.isNotBlank()
                                val cardSurfaceColor =
                                    when {
                                        isSelfFramedMemory -> Color.Transparent
                                        isCardPaper -> Color(0xFFFFF3E6)
                                        else -> Color(0xFF1A1A1A)
                                    }
                                val cardBorderColor = if (isCardPaper) Color(0x1C49303F) else Color(0x1CFFF3E6)
                                val cardShape = RoundedCornerShape(if (isCaptionedPrint) 3.dp else 24.dp)
                                val cardBoundsModifier =
                                    if (isSelfFramedMemory) {
                                        Modifier.widthIn(max = cardWidth).heightIn(max = cardHeight)
                                    } else {
                                        Modifier.size(cardWidth, cardHeight)
                                    }
                                val cardBorderModifier =
                                    if (panel is ImageRewindPanelUiState) {
                                        Modifier
                                    } else {
                                        Modifier.border(0.5.dp, cardBorderColor, cardShape)
                                    }

                                val sharedModifier =
                                    if (!reduceMotion && sharedScope != null && visibilityScope != null) {
                                        with(sharedScope) {
                                            Modifier.sharedBounds(
                                                sharedContentState = rememberSharedContentState(key = rewindPanelSharedKey(panelIndex)),
                                                animatedVisibilityScope = visibilityScope,
                                            )
                                        }
                                    } else {
                                        Modifier
                                    }

                                val frontDragModifier =
                                    if (depth == 0) {
                                        Modifier.pointerInput(cardId, cardSizeDp.width, reduceMotion) {
                                            val velocityTracker = VelocityTracker()
                                            var cumulativeDp = Offset.Zero
                                            detectDragGestures(
                                                onDragStart = {
                                                    cumulativeDp = Offset.Zero
                                                    velocityTracker.resetTracking()
                                                    interactionTick++
                                                    isPressPaused = true
                                                },
                                                onDragCancel = {
                                                    isPressPaused = false
                                                    gestureState.finish(
                                                        id = cardId,
                                                        predicted = Offset.Zero,
                                                        cardWidth = cardSizeDp.width,
                                                        isFront = true,
                                                        reducedMotion = reduceMotion,
                                                    )
                                                },
                                                onDragEnd = {
                                                    isPressPaused = false
                                                    val velocityPx = velocityTracker.calculateVelocity()
                                                    val predicted =
                                                        cumulativeDp +
                                                            Offset(
                                                                x = (velocityPx.x / density.density) * 0.2f,
                                                                y = (velocityPx.y / density.density) * 0.2f,
                                                            )
                                                    val dismissed =
                                                        gestureState.finish(
                                                            id = cardId,
                                                            predicted = predicted,
                                                            cardWidth = cardSizeDp.width,
                                                            isFront = true,
                                                            reducedMotion = reduceMotion,
                                                        )
                                                    if (dismissed) {
                                                        if (gestureState.departureDirection < 0f) {
                                                            goToNextPanel()
                                                        } else if (currentPanelIndex > 0) {
                                                            goToPreviousPanel()
                                                        } else {
                                                            gestureState.activate(cardId)
                                                        }
                                                    }
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                                    cumulativeDp +=
                                                        Offset(
                                                            x = dragAmount.x / density.density,
                                                            y = dragAmount.y / density.density,
                                                        )
                                                    gestureState.drag(cardId, cumulativeDp)
                                                },
                                            )
                                        }
                                    } else {
                                        Modifier
                                    }

                                val rearScrimAlpha =
                                    when (depth) {
                                        0 -> 0f
                                        1 -> (1f - clarity) * 0.22f
                                        else -> (1f - clarity) * 0.36f
                                    }
                                val rearSemanticsAndClickModifier =
                                    if (depth > 0) {
                                        val fallbackLabel =
                                            stringResource(
                                                Res.string.rewind_memory_fallback_label,
                                                panelIndex + 1,
                                            )
                                        val label = panel.chapterTitle.ifBlank { fallbackLabel }
                                        Modifier
                                            .clearAndSetSemantics {
                                                role = Role.Button
                                                contentDescription = label
                                                onClick {
                                                    promotePanel(panelIndex)
                                                    true
                                                }
                                            }.clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                role = Role.Button,
                                            ) {
                                                promotePanel(panelIndex)
                                            }
                                    } else {
                                        Modifier
                                    }
                                val frontTapModifier =
                                    if (depth == 0) {
                                        Modifier.pointerInput(panelIndex) {
                                            detectTapGestures(
                                                onPress = {
                                                    interactionTick++
                                                    isPressPaused = true
                                                    try {
                                                        awaitRelease()
                                                    } finally {
                                                        isPressPaused = false
                                                    }
                                                },
                                                onTap = { offset ->
                                                    if (offset.x < size.width / 2f) {
                                                        goToPreviousPanel()
                                                    } else {
                                                        goToNextPanel()
                                                    }
                                                },
                                            )
                                        }
                                    } else {
                                        Modifier
                                    }

                                Box(
                                    modifier =
                                        Modifier
                                            .zIndex((panels.size - panelIndex).toFloat())
                                            .graphicsLayer {
                                                translationX = animOffsetX.dp.toPx()
                                                translationY = animOffsetY.dp.toPx()
                                                scaleX = animScale
                                                scaleY = animScale
                                                alpha = animAlpha
                                            }.then(cardBoundsModifier)
                                            .then(sharedModifier)
                                            .shadow(
                                                elevation =
                                                    when {
                                                        isDraggingThis -> 24.dp
                                                        depth == 0 -> 16.dp
                                                        else -> 6.dp
                                                    },
                                                shape = cardShape,
                                            ).clip(cardShape)
                                            .background(cardSurfaceColor)
                                            .then(cardBorderModifier)
                                            .then(frontDragModifier)
                                            .then(frontTapModifier)
                                            .then(rearSemanticsAndClickModifier),
                                ) {
                                    CompositionLocalProvider(
                                        LocalRewindInStackCard provides true,
                                        LocalWorkspacePlaybackInsets provides WindowInsets(0, 0, 0, 0),
                                    ) {
                                        content(panel)
                                    }
                                    Box(
                                        modifier =
                                            Modifier
                                                .matchParentSize()
                                                .background(stageBackgroundColor.copy(alpha = rearScrimAlpha)),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            controls = {
                RewindStoryChrome(
                    activePanel = panels[safePanelIndex],
                    totalPanels = panels.size,
                    currentPanelIndex = safePanelIndex,
                    isPlaying = isPlaying,
                    accentColor = accentColor,
                    onPrevious = ::goToPreviousPanel,
                    onTogglePlayPause = {
                        interactionTick++
                        isPlaying = !isPlaying
                    },
                    onNext = ::goToNextPanel,
                    onPause = {
                        interactionTick++
                        isPlaying = false
                    },
                    onExit = onExit,
                    onMenuPauseChange = {
                        interactionTick++
                        actionMenuOpen = it
                    },
                    onTopChromeHeightChange = { topChromeHeight = it },
                    onBottomChromeHeightChange = { bottomChromeHeight = it },
                    isIdle = isChromeIdle,
                    enabledActions = enabledActions,
                    onStoryEvent = onStoryEvent,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = entranceAlpha.value * (1f - easeDismiss(dismissProgress.value)) },
                )
            },
        )
    }
}

private fun stackAnimationSpec(
    reduceMotion: Boolean,
    immediate: Boolean,
): FiniteAnimationSpec<Float> =
    if (reduceMotion || immediate) {
        tween(durationMillis = 0)
    } else {
        spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.88f)
    }

private fun panelStableId(
    index: Int,
    panel: RewindPanelUiState,
): String {
    val source = (panel as? InspectableRewindPanel)?.sourceId?.toString() ?: panel.chapterTitle
    return "panel-$index-${panel::class.simpleName}-$source"
}

// A mild ease-in: the gesture reads as slightly softened rather than raw 1:1 finger
// tracking, without the long dead zone a stronger curve gives at the very start.
private val dismissEasing = CubicBezierEasing(0.2f, 0f, 1f, 1f)
private const val DISMISS_CARD_MAX_SCALE_DOWN = 0.14f
private const val DISMISS_CARD_MAX_FADE = 0.15f

private fun easeDismiss(progress: Float): Float = dismissEasing.transform(progress.coerceIn(0f, 1f))
