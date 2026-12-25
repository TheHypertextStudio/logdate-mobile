@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.logdate.feature.rewind.ui.detail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.domain.rewind.RewindParams
import app.logdate.client.domain.rewind.rewindPeriodLastInstant
import app.logdate.feature.rewind.ui.AudioPanelPlaybackUiState
import app.logdate.feature.rewind.ui.InspectableRewindPanel
import app.logdate.feature.rewind.ui.LocalRewindSceneTitle
import app.logdate.feature.rewind.ui.RewindDetailUiState
import app.logdate.feature.rewind.ui.RewindDetailViewModel
import app.logdate.feature.rewind.ui.RewindPanelUiState
import app.logdate.feature.rewind.ui.RewindSceneEnd
import app.logdate.feature.rewind.ui.UndoHideState
import app.logdate.feature.rewind.ui.rewindSceneBounds
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.navigation.ROUTE_LOADING_TAG
import app.logdate.ui.theme.Spacing
import app.logdate.util.toReadableDateShort
import kotlinx.coroutines.launch
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.delete_rewind_dialog_cancel
import logdate.client.feature.rewind.generated.resources.delete_rewind_dialog_confirm
import logdate.client.feature.rewind.generated.resources.delete_rewind_dialog_message
import logdate.client.feature.rewind.generated.resources.delete_rewind_dialog_title
import logdate.client.feature.rewind.generated.resources.rewind_detail_close
import logdate.client.feature.rewind.generated.resources.rewind_detail_load_failed
import logdate.client.feature.rewind.generated.resources.rewind_detail_not_found
import logdate.client.feature.rewind.generated.resources.rewind_hidden_snackbar
import logdate.client.feature.rewind.generated.resources.rewind_undo
import logdate.client.feature.rewind.generated.resources.share_rewind_chooser_title
import logdate.client.feature.rewind.generated.resources.share_rewind_panel_caption
import logdate.client.feature.rewind.generated.resources.share_rewind_panel_text_template
import logdate.client.feature.rewind.generated.resources.share_rewind_stats_caption
import logdate.client.feature.rewind.generated.resources.share_rewind_stats_chooser_title
import logdate.client.feature.rewind.generated.resources.share_rewind_stats_heading_location
import logdate.client.feature.rewind.generated.resources.share_rewind_stats_heading_theme
import logdate.client.feature.rewind.generated.resources.share_rewind_stats_label_entries
import logdate.client.feature.rewind.generated.resources.share_rewind_stats_label_people
import logdate.client.feature.rewind.generated.resources.share_rewind_stats_label_photos
import logdate.client.feature.rewind.generated.resources.share_rewind_stats_subtitle_template
import logdate.client.feature.rewind.generated.resources.share_rewind_stats_text_template
import logdate.client.ui.generated.resources.common_try_again
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * The main screen to interact with a Rewind in an immersive spatial memory stack.
 *
 * @param rewindId Unique identifier of the rewind to display
 * @param onExitRewind Callback invoked when user exits the rewind view
 * @param viewModel ViewModel managing rewind data and state
 * @param period The period the opening card showed; opens that period's Rewind when
 *   [rewindId] no longer exists
 */
@Composable
fun RewindDetailScreen(
    rewindId: Uuid,
    onExitRewind: () -> Unit,
    viewModel: RewindDetailViewModel = koinViewModel(),
    modifier: Modifier = Modifier,
    period: RewindParams? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(rewindId, period) {
        viewModel.loadRewind(rewindId, period)
    }

    val coroutineScope = rememberCoroutineScope()
    val currentRewind by viewModel.currentRewind.collectAsStateWithLifecycle()
    val replySheetState by viewModel.replySheetState.collectAsStateWithLifecycle()
    val deletePromptVisible by viewModel.deletePromptVisible.collectAsStateWithLifecycle()
    val isFirstView by viewModel.isFirstView.collectAsStateWithLifecycle()
    val audioPlaybackState by viewModel.audioPlaybackState.collectAsStateWithLifecycle()
    val undoHideState by viewModel.undoHideState.collectAsStateWithLifecycle()

    val onSharePanel: (RewindPanelUiState) -> Unit = { panel ->
        coroutineScope.launch {
            val shareContent =
                when (val result = panel.toShareContent()) {
                    PanelShareResult.NotShareable -> return@launch
                    is PanelShareResult.Ready -> result.content
                }
            val request =
                RewindShareRequest(
                    text = getString(Res.string.share_rewind_panel_text_template, shareContent.text),
                    title = getString(Res.string.share_rewind_panel_caption),
                    chooserTitle = getString(Res.string.share_rewind_chooser_title),
                    visual = shareContent.visual,
                )
            viewModel.sharePanel(request)
        }
    }

    val shareRewindStats: (() -> Unit)? =
        currentRewind?.let { rewind ->
            {
                coroutineScope.launch {
                    val request =
                        RewindStatsShareRequest(
                            text = getString(Res.string.share_rewind_stats_text_template, rewind.title),
                            title = getString(Res.string.share_rewind_stats_caption),
                            chooserTitle = getString(Res.string.share_rewind_stats_chooser_title),
                            subtitle =
                                getString(
                                    Res.string.share_rewind_stats_subtitle_template,
                                    rewind.startDate.toReadableDateShort(),
                                    rewindPeriodLastInstant(rewind.startDate, rewind.endDate).toReadableDateShort(),
                                ),
                            entriesLabel = getString(Res.string.share_rewind_stats_label_entries),
                            photosLabel = getString(Res.string.share_rewind_stats_label_photos),
                            peopleLabel = getString(Res.string.share_rewind_stats_label_people),
                            themeHeadingLabel = getString(Res.string.share_rewind_stats_heading_theme),
                            locationHeadingLabel = getString(Res.string.share_rewind_stats_heading_location),
                        )
                    viewModel.shareRewindStats(request)
                }
            }
        }

    val enabledActions =
        buildSet {
            add(RewindStoryActionKind.CHAPTERS)
            add(RewindStoryActionKind.INSPECT_MEMORY)
            add(RewindStoryActionKind.REPLY_TO_PROMPT)
            if (shareRewindStats != null) {
                add(RewindStoryActionKind.SHARE_STATS)
            }
            add(RewindStoryActionKind.SHARE_PANEL)
            add(RewindStoryActionKind.DELETE_REWIND)
        }

    RewindDetailScreenContent(
        uiState = uiState,
        onExitRewind = onExitRewind,
        modifier = modifier,
        rewindId = rewindId,
        isFirstView = isFirstView,
        onFirstViewConsumed = viewModel::onFirstViewConsumed,
        externalPause = replySheetState is ReflectionReplySheetState.Open || deletePromptVisible,
        accentColor = currentRewind?.accentColor() ?: Color.White,
        enabledActions = enabledActions,
        onStoryEvent = { event ->
            when (event) {
                is RewindStoryEvent.SharePanel -> onSharePanel(event.panel)

                RewindStoryEvent.ShareStats -> shareRewindStats?.invoke()

                is RewindStoryEvent.ReplyToPrompt -> viewModel.onReplyRequested(event.panel)

                RewindStoryEvent.DeleteRewind -> viewModel.onDeleteRequested()

                RewindStoryEvent.OpenChapters,
                is RewindStoryEvent.InspectPanel,
                -> Unit
            }
        },
        audioPlaybackState = audioPlaybackState,
        onToggleAudioPlayback = viewModel::toggleAudioPlayback,
        onRetry = viewModel::retry,
        curation =
            RewindCurationControls.Enabled(
                onHideSource = viewModel::hideContent,
                undoState = undoHideState,
                onUndoHide = viewModel::undoLastHide,
                initialClosingNote = currentRewind?.closingNote.orEmpty(),
                onSaveClosingNote = viewModel::saveClosingNote,
            ),
    )

    val openSheet = replySheetState as? ReflectionReplySheetState.Open
    if (openSheet != null) {
        ReflectionPromptReplySheet(
            state = openSheet,
            onSave = viewModel::onReplySubmitted,
            onDismiss = viewModel::onReplyDismissed,
        )
    }

    if (deletePromptVisible) {
        AlertDialog(
            onDismissRequest = viewModel::onDeleteCancelled,
            title = { Text(stringResource(Res.string.delete_rewind_dialog_title), modifier = Modifier.headingText()) },
            text = { Text(stringResource(Res.string.delete_rewind_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.onDeleteConfirmed(onDeleted = onExitRewind) },
                ) {
                    Text(stringResource(Res.string.delete_rewind_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onDeleteCancelled) {
                    Text(stringResource(Res.string.delete_rewind_dialog_cancel))
                }
            },
        )
    }
}

sealed interface RewindOverlay {
    data object None : RewindOverlay

    data object Chapters : RewindOverlay

    data class Inspect(
        val panel: InspectableRewindPanel,
    ) : RewindOverlay

    data object PostViewing : RewindOverlay
}

sealed interface RewindCurationControls {
    data object Disabled : RewindCurationControls

    data class Enabled(
        val onHideSource: (Uuid) -> Unit,
        val undoState: UndoHideState = UndoHideState.Hidden,
        val onUndoHide: () -> Unit = {},
        val initialClosingNote: String = "",
        val onSaveClosingNote: (String) -> Unit = {},
    ) : RewindCurationControls
}

@Composable
fun RewindDetailScreenContent(
    uiState: RewindDetailUiState,
    onExitRewind: () -> Unit,
    modifier: Modifier = Modifier,
    rewindId: Uuid? = null,
    isFirstView: Boolean = false,
    onFirstViewConsumed: () -> Unit = {},
    externalPause: Boolean = false,
    accentColor: Color = Color.White,
    enabledActions: Set<RewindStoryActionKind> = emptySet(),
    onStoryEvent: (RewindStoryEvent) -> Unit = {},
    audioPlaybackState: AudioPanelPlaybackUiState = AudioPanelPlaybackUiState.Idle,
    onToggleAudioPlayback: (Uuid, String) -> Unit = { _, _ -> },
    onRetry: () -> Unit = {},
    curation: RewindCurationControls = RewindCurationControls.Disabled,
) {
    var overlay by remember { mutableStateOf<RewindOverlay>(RewindOverlay.None) }
    var restartKey by rememberSaveable { mutableStateOf(0) }
    var currentIndex by rememberSaveable { mutableIntStateOf(0) }
    var jumpRequest by remember { mutableStateOf<PanelJumpRequest>(PanelJumpRequest.None) }
    var jumpNonce by remember { mutableIntStateOf(0) }
    val storyActions =
        buildSet {
            addAll(enabledActions)
            add(RewindStoryActionKind.CHAPTERS)
            if (curation is RewindCurationControls.Enabled) {
                add(RewindStoryActionKind.INSPECT_MEMORY)
            }
        }

    val rootBoundsModifier =
        if (rewindId != null) {
            Modifier.rewindSceneBounds(rewindId, RewindSceneEnd.Story)
        } else {
            Modifier
        }

    Box(modifier = modifier.fillMaxSize().then(rootBoundsModifier)) {
        ContentSwap(targetState = uiState, contentKey = { it::class }) { currentState ->
            when (currentState) {
                is RewindDetailUiState.Loading -> {
                    RewindLoadingScreen(modifier = Modifier.fillMaxSize())
                }

                is RewindDetailUiState.Success -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                            val sharedTransitionScope = this@SharedTransitionLayout
                            ContentSwap(
                                targetState = overlay == RewindOverlay.Chapters,
                                contentKey = { it },
                                modifier = Modifier.fillMaxSize(),
                            ) { showingChapters ->
                                val visibilityScope: AnimatedVisibilityScope = this
                                if (showingChapters) {
                                    CompositionLocalProvider(
                                        LocalRewindSharedTransitionScope provides sharedTransitionScope,
                                        LocalRewindAnimatedVisibilityScope provides visibilityScope,
                                    ) {
                                        RewindChaptersOverlay(
                                            panels = currentState.panels,
                                            currentIndex = currentIndex,
                                            onSelectPanel = { target ->
                                                currentIndex = target
                                                jumpNonce++
                                                jumpRequest = PanelJumpRequest.To(index = target, nonce = jumpNonce)
                                                overlay = RewindOverlay.None
                                            },
                                            onDismiss = { overlay = RewindOverlay.None },
                                        )
                                    }
                                } else {
                                    CompositionLocalProvider(
                                        LocalRewindSharedTransitionScope provides sharedTransitionScope,
                                        LocalRewindAnimatedVisibilityScope provides visibilityScope,
                                        LocalRewindInitialPanelIndex provides currentIndex,
                                    ) {
                                        RewindStoryView(
                                            panels = currentState.panels,
                                            onExit = onExitRewind,
                                            modifier = Modifier.fillMaxSize(),
                                            isFirstView = isFirstView,
                                            onFirstViewConsumed = onFirstViewConsumed,
                                            restartKey = restartKey,
                                            externalPause = externalPause || overlay != RewindOverlay.None,
                                            accentColor = accentColor,
                                            jumpRequest = jumpRequest,
                                            onCurrentIndexChange = { currentIndex = it },
                                            onComplete = { overlay = RewindOverlay.PostViewing },
                                            enabledActions = storyActions,
                                            onStoryEvent = { event ->
                                                when (event) {
                                                    RewindStoryEvent.OpenChapters -> {
                                                        overlay = RewindOverlay.Chapters
                                                    }

                                                    is RewindStoryEvent.InspectPanel -> {
                                                        if (curation is RewindCurationControls.Enabled) {
                                                            overlay = RewindOverlay.Inspect(event.panel)
                                                        }
                                                    }

                                                    RewindStoryEvent.DeleteRewind,
                                                    is RewindStoryEvent.ReplyToPrompt,
                                                    is RewindStoryEvent.SharePanel,
                                                    RewindStoryEvent.ShareStats,
                                                    -> {
                                                        onStoryEvent(event)
                                                    }
                                                }
                                            },
                                            content = { panel ->
                                                val opensStory = panel == currentState.panels.firstOrNull()
                                                CompositionLocalProvider(
                                                    LocalRewindSceneTitle provides rewindId.takeIf { opensStory },
                                                ) {
                                                    RewindStoryContent(
                                                        panel = panel,
                                                        audioPlaybackState = audioPlaybackState,
                                                        onToggleAudioPlayback = onToggleAudioPlayback,
                                                    )
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        val activeUndoCuration =
                            (curation as? RewindCurationControls.Enabled)
                                ?.takeIf { it.undoState is UndoHideState.Available }
                        Presence(
                            value = activeUndoCuration,
                            axis = PresenceAxis.None,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp),
                        ) { enabledCuration ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFF2B1A24),
                                shadowElevation = 8.dp,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = stringResource(Res.string.rewind_hidden_snackbar),
                                        color = Color(0xFFFFF3E6),
                                    )
                                    TextButton(onClick = enabledCuration.onUndoHide) {
                                        Text(
                                            text = stringResource(Res.string.rewind_undo),
                                            color = Color(0xFFF1C4A3),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    val activeOverlay = overlay
                    if (activeOverlay is RewindOverlay.Inspect && curation is RewindCurationControls.Enabled) {
                        RewindMemoryInspectSheet(
                            panel = activeOverlay.panel,
                            onHideSource = curation.onHideSource,
                            onDismiss = { overlay = RewindOverlay.None },
                        )
                    }
                }

                is RewindDetailUiState.Error -> {
                    RewindErrorScreen(
                        message =
                            stringResource(
                                if (currentState == RewindDetailUiState.Error.NotFound) {
                                    Res.string.rewind_detail_not_found
                                } else {
                                    Res.string.rewind_detail_load_failed
                                },
                            ),
                        onExit = onExitRewind,
                        modifier = Modifier.fillMaxSize(),
                        canRetry = currentState == RewindDetailUiState.Error.LoadingFailed,
                        onRetry = onRetry,
                    )
                }
            }
        }
    }

    if (overlay == RewindOverlay.PostViewing) {
        val closingNoteEditor =
            when (curation) {
                RewindCurationControls.Disabled -> {
                    ClosingNoteEditor.Disabled
                }

                is RewindCurationControls.Enabled -> {
                    ClosingNoteEditor.Enabled(
                        initialNote = curation.initialClosingNote,
                        onSave = curation.onSaveClosingNote,
                    )
                }
            }
        RewindPostViewingSheet(
            onShare = {
                overlay = RewindOverlay.None
                if (RewindStoryActionKind.SHARE_STATS in enabledActions) {
                    onStoryEvent(RewindStoryEvent.ShareStats)
                }
            },
            onWatchAgain = {
                overlay = RewindOverlay.None
                restartKey++
            },
            onDismiss = {
                overlay = RewindOverlay.None
                onExitRewind()
            },
            closingNote = closingNoteEditor,
        )
    }
}

/**
 * Loading screen displayed while rewind data is being fetched.
 *
 * Shows a centered progress indicator with a black background to match
 * the immersive story interface aesthetic.
 *
 * @param modifier Modifier for customizing the loading screen container
 */
@Composable
fun RewindLoadingScreen(modifier: Modifier = Modifier) {
    // The shared route loading tag lets route checks tell a Rewind that is still loading from a blank screen.
    RewindMemoryStage(modifier.testTag(ROUTE_LOADING_TAG)) { availableHeight ->
        RewindMemoryFrame(
            "rewind-story",
            RewindMemoryLoadState.Loading,
            Modifier
                .widthIn(
                    max = RewindReadingMaxWidth,
                ).fillMaxWidth()
                .heightIn(min = minOf(240.dp, availableHeight), max = availableHeight),
        ) {
        }
    }
}

/**
 * Error screen displayed when a Rewind is missing, fails to load, or takes too long.
 *
 * Shows the message on the memory frame with a way out, plus Try again when a second read
 * can help.
 *
 * @param message Error message to display to the user
 * @param onExit Callback invoked when user chooses to exit
 * @param modifier Modifier for customizing the error screen container
 * @param onRetry Reads the Rewind again; null hides Try again
 */
@Composable
fun RewindErrorScreen(
    message: String,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    canRetry: Boolean = false,
    onRetry: () -> Unit = {},
) {
    RewindMemoryStage(modifier) { availableHeight ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            RewindMemoryFrame(
                "rewind-story",
                RewindMemoryLoadState.Unavailable,
                Modifier
                    .widthIn(
                        max = RewindReadingMaxWidth,
                    ).fillMaxWidth()
                    .heightIn(min = minOf(240.dp, availableHeight - ERROR_ACTIONS_HEIGHT), max = availableHeight - ERROR_ACTIONS_HEIGHT),
                errorMessage = message,
            ) { }
            Row(horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                TextButton(onClick = onExit) {
                    Text(stringResource(Res.string.rewind_detail_close), color = Color.White)
                }
                Presence(visible = canRetry, axis = PresenceAxis.Horizontal) {
                    FilledTonalButton(onClick = onRetry) { Text(stringResource(UiRes.string.common_try_again)) }
                }
            }
        }
    }
}

/** Room under the frame for the Close and Try again row. */
private val ERROR_ACTIONS_HEIGHT = 56.dp
