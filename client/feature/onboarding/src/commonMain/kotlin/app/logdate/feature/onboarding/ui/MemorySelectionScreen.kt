@file:Suppress(
    "ktlint:standard:function-naming",
    "ktlint:standard:max-line-length",
)

@file:OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.onboarding.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.logdate.client.media.MediaObject
import app.logdate.client.media.MediaToMeasure
import app.logdate.client.permissions.MediaLibraryPermissionState
import app.logdate.client.permissions.rememberMediaLibraryPermissionState
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.common.touchShortcut
import app.logdate.ui.media.grid.MediaTile
import app.logdate.ui.media.grid.PhotoGrid
import app.logdate.ui.media.grid.PhotoGridDefaults
import app.logdate.ui.media.grid.rememberPhotoShapes
import app.logdate.ui.media.mediaDescription
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.notes.NoteMediaImage
import app.logdate.ui.notes.NoteMediaKind
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepScaffoldDefaults
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.onMediaScrim
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import logdate.client.feature.onboarding.generated.resources.Res
import logdate.client.feature.onboarding.generated.resources.all_memories
import logdate.client.feature.onboarding.generated.resources.continue_with_memories_count
import logdate.client.feature.onboarding.generated.resources.continue_without_importing_memories
import logdate.client.feature.onboarding.generated.resources.enable
import logdate.client.feature.onboarding.generated.resources.memory_access_needed
import logdate.client.feature.onboarding.generated.resources.memory_access_needed_body
import logdate.client.feature.onboarding.generated.resources.memory_import_failed_body
import logdate.client.feature.onboarding.generated.resources.memory_load_failed_body
import logdate.client.feature.onboarding.generated.resources.memory_no_recent_items_body
import logdate.client.feature.onboarding.generated.resources.moments_that_might_matter_most
import logdate.client.feature.onboarding.generated.resources.select_memories
import logdate.client.ui.generated.resources.common_back
import logdate.client.ui.generated.resources.common_close
import logdate.client.ui.generated.resources.common_retry
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Duration
import logdate.client.ui.generated.resources.Res as UiRes

const val MEMORY_SELECTION_ROOT_TAG = "onboarding_memory_selection_root"
const val MEMORY_SELECTION_PERMISSION_ACTION_TAG = "onboarding_memory_selection_permission_action"
const val MEMORY_SELECTION_STATUS_ACTION_TAG = "onboarding_memory_selection_status_action"
const val MEMORY_SELECTION_CONTINUE_TAG = "onboarding_memory_selection_continue"

/**
 * UI state for the memory selection screen.
 */
data class MemorySelectionUiState(
    val allMemories: List<MediaObject> = emptyList(),
    val aiCuratedMemories: List<MediaObject> = emptyList(),
    val selectedMemoryIds: Set<String> = emptySet(),
    val isLoading: Boolean = true,
    val hasMoreMemories: Boolean = true,
    val isLoadingMore: Boolean = false,
    val loadFailed: Boolean = false,
    val isImporting: Boolean = false,
    val importFailed: Boolean = false,
)

/**
 * Screen for selecting memories to import during onboarding.
 * Features AI-curated high emotional salience content and infinite scroll.
 */
@OptIn(ExperimentalMaterial3Api::class)
private const val SUGGESTED_MEMORY_LIMIT = 6

/** How long to hold a thumbnail before its larger preview opens. */
private const val PREVIEW_PRESS_MILLIS = 500L

@Composable
fun MemorySelectionScreen(
    uiState: MemorySelectionUiState,
    onBack: () -> Unit,
    onContinue: () -> Unit,
    onToggleMemorySelection: (String) -> Unit,
    onLoadMoreMemories: () -> Unit,
    onRefreshMemories: () -> Unit,
    modifier: Modifier = Modifier,
    permissionState: MediaLibraryPermissionState = rememberMediaLibraryPermissionState(),
) {
    var expandedMemory by remember { mutableStateOf<MediaObject?>(null) }

    LaunchedEffect(permissionState.hasPermission) {
        if (permissionState.hasPermission) {
            onRefreshMemories()
        }
    }

    SharedTransitionLayout {
        val sharedTransitionScope = this

        AnimatedVisibility(
            visible = true,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            val animatedVisibilityScope = this

            Scaffold(
                modifier = modifier,
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(Res.string.select_memories), modifier = Modifier.headingText()) },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(
                                    Icons.AutoMirrored.Default.ArrowBack,
                                    contentDescription = stringResource(UiRes.string.common_back),
                                )
                            }
                        },
                    )
                },
                // The list paginates as you scroll, so a Continue button at the end of it is
                // unreachable on any real photo library. Pinning it to the Scaffold keeps the
                // way forward on screen no matter how much media loads.
                bottomBar = {
                    ContinueMemoryImportButton(
                        onContinue = onContinue,
                        selectedCount = uiState.selectedMemoryIds.size,
                        isImporting = uiState.isImporting,
                        importFailed = uiState.importFailed,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surface)
                                .navigationBarsPadding()
                                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    )
                },
            ) { contentPadding ->
                Box {
                    with(sharedTransitionScope) {
                        MemorySelectionAdaptiveContent(
                            uiState = uiState,
                            onToggleMemorySelection = onToggleMemorySelection,
                            onLoadMoreMemories = onLoadMoreMemories,
                            hasMediaPermission = permissionState.hasPermission,
                            onRequestMediaPermission = permissionState.requestPermission,
                            onRetryLoad = onRefreshMemories,
                            onMemoryLongPress = { memory -> expandedMemory = memory },
                            onMemoryLongPressEnd = { expandedMemory = null },
                            expandedMemory = expandedMemory,
                            animatedVisibilityScope = animatedVisibilityScope,
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(contentPadding),
                        )
                    }

                    // Expanded memory overlay with shared element transition
                    AnimatedVisibility(
                        visible = expandedMemory != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        val visibilityScope = this
                        expandedMemory?.let { memory ->
                            with(sharedTransitionScope) {
                                ExpandedMemoryOverlay(
                                    memory = memory,
                                    onDismiss = { expandedMemory = null },
                                    animatedVisibilityScope = visibilityScope,
                                    // The page draws its top bar and button over what is behind them.
                                    modifier = Modifier.padding(contentPadding),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedTransitionScope.MemorySelectionAdaptiveContent(
    uiState: MemorySelectionUiState,
    onToggleMemorySelection: (String) -> Unit,
    onLoadMoreMemories: () -> Unit,
    hasMediaPermission: Boolean,
    onRequestMediaPermission: () -> Unit,
    onRetryLoad: () -> Unit,
    onMemoryLongPress: (MediaObject) -> Unit,
    onMemoryLongPressEnd: () -> Unit,
    expandedMemory: MediaObject?,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
) {
    FoldableTabletopLayout(
        modifier = modifier,
        minPaneHeight = 260.dp,
        topPane = {
            MemorySelectionTopPane(
                uiState = uiState,
                hasMediaPermission = hasMediaPermission,
                onRequestMediaPermission = onRequestMediaPermission,
                onRetryLoad = onRetryLoad,
                onToggleMemorySelection = onToggleMemorySelection,
                onMemoryLongPress = onMemoryLongPress,
                onMemoryLongPressEnd = onMemoryLongPressEnd,
                expandedMemory = expandedMemory,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.fillMaxSize(),
            )
        },
        bottomPane = {
            MemorySelectionBottomPane(
                uiState = uiState,
                hasMediaPermission = hasMediaPermission,
                onToggleMemorySelection = onToggleMemorySelection,
                onLoadMoreMemories = onLoadMoreMemories,
                onMemoryLongPress = onMemoryLongPress,
                onMemoryLongPressEnd = onMemoryLongPressEnd,
                expandedMemory = expandedMemory,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.fillMaxSize(),
            )
        },
        standardContent = {
            FoldableBookLayout(
                modifier = Modifier.fillMaxSize(),
                minPaneWidth = 320.dp,
                startPane = {
                    MemorySelectionTopPane(
                        uiState = uiState,
                        hasMediaPermission = hasMediaPermission,
                        onRequestMediaPermission = onRequestMediaPermission,
                        onRetryLoad = onRetryLoad,
                        onToggleMemorySelection = onToggleMemorySelection,
                        onMemoryLongPress = onMemoryLongPress,
                        onMemoryLongPressEnd = onMemoryLongPressEnd,
                        expandedMemory = expandedMemory,
                        animatedVisibilityScope = animatedVisibilityScope,
                        modifier = Modifier.fillMaxSize(),
                    )
                },
                endPane = {
                    MemorySelectionBottomPane(
                        uiState = uiState,
                        hasMediaPermission = hasMediaPermission,
                        onToggleMemorySelection = onToggleMemorySelection,
                        onLoadMoreMemories = onLoadMoreMemories,
                        onMemoryLongPress = onMemoryLongPress,
                        onMemoryLongPressEnd = onMemoryLongPressEnd,
                        expandedMemory = expandedMemory,
                        animatedVisibilityScope = animatedVisibilityScope,
                        modifier = Modifier.fillMaxSize(),
                    )
                },
                standardContent = {
                    MemorySelectionContent(
                        uiState = uiState,
                        onToggleMemorySelection = onToggleMemorySelection,
                        onLoadMoreMemories = onLoadMoreMemories,
                        hasMediaPermission = hasMediaPermission,
                        onRequestMediaPermission = onRequestMediaPermission,
                        onRetryLoad = onRetryLoad,
                        onMemoryLongPress = onMemoryLongPress,
                        onMemoryLongPressEnd = onMemoryLongPressEnd,
                        expandedMemory = expandedMemory,
                        animatedVisibilityScope = animatedVisibilityScope,
                        modifier = Modifier.fillMaxSize(),
                    )
                },
            )
        },
    )
}

/** The upper or leading half of a half-folded phone: what is wrong, or the photos suggested first. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedTransitionScope.MemorySelectionTopPane(
    uiState: MemorySelectionUiState,
    hasMediaPermission: Boolean,
    onRequestMediaPermission: () -> Unit,
    onRetryLoad: () -> Unit,
    onToggleMemorySelection: (String) -> Unit,
    onMemoryLongPress: (MediaObject) -> Unit,
    onMemoryLongPressEnd: () -> Unit,
    expandedMemory: MediaObject?,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
) {
    MemoryGrid(
        suggested = uiState.suggestedMemories.takeIf { hasMediaPermission }.orEmpty(),
        memories = emptyList(),
        selectedMemoryIds = uiState.selectedMemoryIds,
        onToggleMemorySelection = onToggleMemorySelection,
        onMemoryLongPress = onMemoryLongPress,
        onMemoryLongPressEnd = onMemoryLongPressEnd,
        expandedMemory = expandedMemory,
        animatedVisibilityScope = animatedVisibilityScope,
        message = memorySelectionMessage(uiState, hasMediaPermission, onRequestMediaPermission, onRetryLoad),
        modifier = modifier,
    )
}

/** The other half of a half-folded phone: every photo. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedTransitionScope.MemorySelectionBottomPane(
    uiState: MemorySelectionUiState,
    hasMediaPermission: Boolean,
    onToggleMemorySelection: (String) -> Unit,
    onLoadMoreMemories: () -> Unit,
    onMemoryLongPress: (MediaObject) -> Unit,
    onMemoryLongPressEnd: () -> Unit,
    expandedMemory: MediaObject?,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
) {
    MemoryGrid(
        suggested = emptyList(),
        memories = uiState.allMemories.takeIf { hasMediaPermission }.orEmpty(),
        selectedMemoryIds = uiState.selectedMemoryIds,
        onToggleMemorySelection = onToggleMemorySelection,
        onMemoryLongPress = onMemoryLongPress,
        onMemoryLongPressEnd = onMemoryLongPressEnd,
        expandedMemory = expandedMemory,
        animatedVisibilityScope = animatedVisibilityScope,
        isLoading = hasMediaPermission && (uiState.isLoading || uiState.isLoadingMore),
        onLoadMore = onLoadMoreMemories.takeIf { uiState.hasMoreMemories },
        modifier = modifier,
    )
}

/** Everything on one page, where the screen isn't folded. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedTransitionScope.MemorySelectionContent(
    uiState: MemorySelectionUiState,
    onToggleMemorySelection: (String) -> Unit,
    onLoadMoreMemories: () -> Unit,
    hasMediaPermission: Boolean,
    onRequestMediaPermission: () -> Unit,
    onRetryLoad: () -> Unit,
    onMemoryLongPress: (MediaObject) -> Unit,
    onMemoryLongPressEnd: () -> Unit,
    expandedMemory: MediaObject?,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
) {
    MemoryGrid(
        suggested = uiState.suggestedMemories.takeIf { hasMediaPermission && !uiState.isLoading }.orEmpty(),
        memories = uiState.allMemories.takeIf { hasMediaPermission && !uiState.isLoading }.orEmpty(),
        selectedMemoryIds = uiState.selectedMemoryIds,
        onToggleMemorySelection = onToggleMemorySelection,
        onMemoryLongPress = onMemoryLongPress,
        onMemoryLongPressEnd = onMemoryLongPressEnd,
        expandedMemory = expandedMemory,
        animatedVisibilityScope = animatedVisibilityScope,
        message = memorySelectionMessage(uiState, hasMediaPermission, onRequestMediaPermission, onRetryLoad),
        isLoading = hasMediaPermission && (uiState.isLoading || uiState.isLoadingMore),
        onLoadMore = onLoadMoreMemories.takeIf { uiState.hasMoreMemories && !uiState.isLoading },
        modifier = modifier.testTag(MEMORY_SELECTION_ROOT_TAG),
    )
}

private val MemorySelectionUiState.suggestedMemories: List<MediaObject>
    get() = aiCuratedMemories.take(SUGGESTED_MEMORY_LIMIT)

/** What stands in for the photos when there are none to show, or null when there are. */
@Composable
private fun memorySelectionMessage(
    uiState: MemorySelectionUiState,
    hasMediaPermission: Boolean,
    onRequestMediaPermission: () -> Unit,
    onRetryLoad: () -> Unit,
): (@Composable () -> Unit)? =
    when {
        !hasMediaPermission -> {
            {
                MemorySelectionStatusCard(
                    title = stringResource(Res.string.memory_access_needed),
                    body = stringResource(Res.string.memory_access_needed_body),
                    actionLabel = stringResource(Res.string.enable),
                    onAction = onRequestMediaPermission,
                    actionTag = MEMORY_SELECTION_PERMISSION_ACTION_TAG,
                )
            }
        }

        uiState.isLoading -> {
            null
        }

        uiState.loadFailed || (uiState.aiCuratedMemories.isEmpty() && uiState.allMemories.isEmpty()) -> {
            {
                MemorySelectionStatusCard(
                    body =
                        stringResource(
                            if (uiState.loadFailed) Res.string.memory_load_failed_body else Res.string.memory_no_recent_items_body,
                        ),
                    actionLabel = stringResource(UiRes.string.common_retry),
                    onAction = onRetryLoad,
                    actionTag = MEMORY_SELECTION_STATUS_ACTION_TAG,
                )
            }
        }

        else -> {
            null
        }
    }

/**
 * Photos and videos to pick from, in the app's photo grid. One grid scrolls the whole pane, so
 * everything in it can be reached.
 *
 * @param onLoadMore Asks for older photos once the end is in view, or null when there are none.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedTransitionScope.MemoryGrid(
    suggested: List<MediaObject>,
    memories: List<MediaObject>,
    selectedMemoryIds: Set<String>,
    onToggleMemorySelection: (String) -> Unit,
    onMemoryLongPress: (MediaObject) -> Unit,
    onMemoryLongPressEnd: () -> Unit,
    expandedMemory: MediaObject?,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
    message: (@Composable () -> Unit)? = null,
    isLoading: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
) {
    val shapes =
        rememberPhotoShapes(
            remember(suggested, memories) {
                (suggested + memories).map { MediaToMeasure(it.uri, isVideo = it is MediaObject.Video) }
            },
        )
    val suggestedUris = remember(suggested) { suggested.mapTo(mutableSetOf()) { it.uri } }
    PhotoGrid(
        modifier = modifier,
        contentPadding = PaddingValues(Spacing.lg),
        photoHeight = PhotoGridDefaults.SmallPhotos,
        isReady = shapes.isReady,
    ) {
        fun tiles(
            section: String,
            items: List<MediaObject>,
        ) = photos(items, key = { "$section:${it.uri}" }, shape = { shapes.shapeOf(it.uri) }) { memory, tileModifier, shorterSidePx ->
            // Only one of two tiles of the same photo can grow into its preview.
            val grows = expandedMemory != memory && (section == SUGGESTED_SECTION || memory.uri !in suggestedUris)
            MemoryThumbnail(
                memory = memory,
                isSelected = memory.uri in selectedMemoryIds,
                onToggleSelection = { onToggleMemorySelection(memory.uri) },
                onLongPress = { onMemoryLongPress(memory) },
                onLongPressEnd = onMemoryLongPressEnd,
                shorterSidePx = shorterSidePx,
                transition =
                    if (grows) {
                        Modifier.sharedElement(rememberSharedContentState("memory-${memory.uri}"), animatedVisibilityScope)
                    } else {
                        Modifier
                    },
                modifier = tileModifier,
            )
        }

        if (message != null) wide(key = "message", content = message)
        if (suggested.isNotEmpty()) {
            wide(key = "suggested-title") { MemorySectionHeader(stringResource(Res.string.moments_that_might_matter_most)) }
            tiles(SUGGESTED_SECTION, suggested)
        }
        if (memories.isNotEmpty()) {
            wide(key = "all-title") { MemorySectionHeader(stringResource(Res.string.all_memories)) }
            tiles("all", memories)
        }
        if (isLoading) {
            wide(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = Spacing.xl), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.loadingDescription())
                }
            }
        } else if (onLoadMore != null) {
            wide(key = "more") { LaunchedEffect(Unit) { onLoadMore() } }
        }
    }
}

private const val SUGGESTED_SECTION = "suggested"

/** Section label for a run of thumbnails. */
@Composable
private fun MemorySectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = Spacing.md, bottom = Spacing.sm).headingText(),
    )
}

@Composable
private fun MemorySelectionStatusCard(
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    actionTag: String,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(Spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
        ) {
            Presence(value = title) { shownTitle ->
                Text(
                    text = shownTitle,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onAction, modifier = Modifier.testTag(actionTag)) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun ContinueMemoryImportButton(
    onContinue: () -> Unit,
    selectedCount: Int = 0,
    isImporting: Boolean = false,
    importFailed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = StepScaffoldDefaults.ContentMaxWidth).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            StepPrimaryButton(
                text =
                    if (selectedCount > 0) {
                        stringResource(Res.string.continue_with_memories_count, selectedCount)
                    } else {
                        stringResource(Res.string.continue_without_importing_memories)
                    },
                onClick = onContinue,
                busy = isImporting,
                modifier = Modifier.testTag(MEMORY_SELECTION_CONTINUE_TAG),
            )
            OnboardingActionError(
                if (importFailed) stringResource(Res.string.memory_import_failed_body) else null,
            )
        }
    }
}

/** What a screen reader says for [memory]: its kind and when it was taken. */
@Composable
private fun memoryDescription(memory: MediaObject): String =
    mediaDescription(isVideo = memory is MediaObject.Video, capturedAt = memory.timestamp)

/** A photo or video to pick. Holding it shows it larger until it is let go. */
@Composable
private fun MemoryThumbnail(
    memory: MediaObject,
    isSelected: Boolean,
    onToggleSelection: () -> Unit,
    onLongPress: () -> Unit,
    onLongPressEnd: () -> Unit,
    shorterSidePx: Int,
    transition: Modifier,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val description = memoryDescription(memory)

    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnLongPressEnd by rememberUpdatedState(onLongPressEnd)
    // Letting go after a look at the photo leaves the pick as it was.
    var wasHeld by remember { mutableStateOf(false) }
    LaunchedEffect(interactionSource) {
        snapshotFlow { isPressed }.drop(1).collectLatest { pressed ->
            if (pressed) {
                wasHeld = false
                delay(PREVIEW_PRESS_MILLIS)
                wasHeld = true
                currentOnLongPress()
            } else {
                currentOnLongPressEnd()
            }
        }
    }

    MediaTile(
        mediaRef = memory.uri,
        isVideo = memory is MediaObject.Video,
        modifier = modifier,
        action =
            Modifier
                .toggleable(
                    value = isSelected,
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Checkbox,
                    onValueChange = { if (!wasHeld) onToggleSelection() },
                ).semantics { contentDescription = description },
        shorterSidePx = shorterSidePx,
        isPicked = isSelected,
        transition = transition,
    )
}

/** The photo being held, whole and on black. */
@Composable
private fun SharedTransitionScope.ExpandedMemoryOverlay(
    memory: MediaObject,
    onDismiss: () -> Unit,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim)
                .touchShortcut(onTap = onDismiss),
    ) {
        NoteMediaImage(
            mediaRef = memory.uri,
            kind = if (memory is MediaObject.Video) NoteMediaKind.Video else NoteMediaKind.Photo,
            contentDescription = memoryDescription(memory),
            contentScale = ContentScale.Fit,
            modifier =
                Modifier
                    .fillMaxSize()
                    .sharedElement(rememberSharedContentState("memory-${memory.uri}"), animatedVisibilityScope),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.sm)) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(UiRes.string.common_close),
                tint = MaterialTheme.colorScheme.onMediaScrim,
            )
        }
    }
}

@Preview
@Composable
private fun MemorySelectionScreenPreview() {
    LogDateTheme {
        val sampleMemories =
            (1..20).map { index ->
                if (index % 3 == 0) {
                    MediaObject.Video(
                        uri = "sample$index",
                        size = 2048,
                        name = "VID_$index.mp4",
                        timestamp = Clock.System.now(),
                        duration = kotlin.time.Duration.parse("30s"),
                    )
                } else {
                    MediaObject.Image(
                        uri = "sample$index",
                        size = 1024,
                        name = "IMG_$index.jpg",
                        timestamp = Clock.System.now(),
                    )
                }
            }

        MemorySelectionScreen(
            uiState =
                MemorySelectionUiState(
                    allMemories = sampleMemories,
                    aiCuratedMemories = sampleMemories.take(6),
                    selectedMemoryIds = setOf("sample1", "sample5"),
                    isLoading = false,
                    hasMoreMemories = true,
                    isLoadingMore = false,
                ),
            onBack = {},
            onContinue = {},
            onToggleMemorySelection = {},
            onLoadMoreMemories = {},
            onRefreshMemories = {},
        )
    }
}
