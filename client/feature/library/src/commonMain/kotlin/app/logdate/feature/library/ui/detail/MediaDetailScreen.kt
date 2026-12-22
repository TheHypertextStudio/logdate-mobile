@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.library.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ScreenShare
import androidx.compose.material.icons.automirrored.filled.StopScreenShare
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.media.audio.AudioPlaybackManager
import app.logdate.client.media.audio.AudioPlaybackMetadata
import app.logdate.client.media.device.AudioRouteRepository
import app.logdate.client.media.device.MediaDeviceKind
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.client.media.device.systemControlledSelection
import app.logdate.feature.editor.ui.video.VideoPlayerContent
import app.logdate.ui.common.formatting.dateAndClockTime
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.media.MediaDeviceSelector
import app.logdate.ui.media.PlaybackSlider
import app.logdate.ui.media.spokenMediaWords
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import app.logdate.ui.workspace.PanelHeader
import app.logdate.ui.workspace.WorkspacePanel
import app.logdate.ui.workspace.WorkspaceSupportingSheet
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.cd_back_to_library
import logdate.client.feature.library.generated.resources.cd_library_photo_full
import logdate.client.feature.library.generated.resources.cd_library_video_badge
import logdate.client.feature.library.generated.resources.cd_pause_audio
import logdate.client.feature.library.generated.resources.cd_play_audio
import logdate.client.feature.library.generated.resources.cd_present
import logdate.client.feature.library.generated.resources.cd_share_memory
import logdate.client.feature.library.generated.resources.cd_stop_presenting
import logdate.client.feature.library.generated.resources.cd_view_full_screen
import logdate.client.feature.library.generated.resources.cd_zoom_in
import logdate.client.feature.library.generated.resources.cd_zoom_out
import logdate.client.feature.library.generated.resources.library_appears_in
import logdate.client.feature.library.generated.resources.library_audio_output
import logdate.client.feature.library.generated.resources.library_audio_recording
import logdate.client.feature.library.generated.resources.library_details_title
import logdate.client.feature.library.generated.resources.library_external_display_audio
import logdate.client.feature.library.generated.resources.library_managed_by_android
import logdate.client.feature.library.generated.resources.library_memory_details
import logdate.client.feature.library.generated.resources.library_memory_title
import logdate.client.feature.library.generated.resources.library_metadata_camera
import logdate.client.feature.library.generated.resources.library_metadata_captured
import logdate.client.feature.library.generated.resources.library_metadata_location
import logdate.client.feature.library.generated.resources.library_metadata_type
import logdate.client.feature.library.generated.resources.library_metadata_type_photo
import logdate.client.feature.library.generated.resources.library_metadata_type_video
import logdate.client.feature.library.generated.resources.library_recording_playback_title
import logdate.client.feature.library.generated.resources.library_stop_presenting
import logdate.client.ui.generated.resources.common_back
import logdate.client.ui.generated.resources.common_share
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.time.Instant
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Stateful media detail screen that loads indexed media by ID and displays its content with metadata.
 */
@Composable
fun MediaDetailScreen(
    mediaId: Uuid,
    onBack: () -> Unit,
    onNavigateToJournal: (Uuid) -> Unit = {},
    onShare: (String) -> Unit = {},
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: MediaDetailViewModel =
        koinViewModel(
            parameters = { parametersOf(mediaId) },
        ),
) {
    val audioRouteRepository: AudioRouteRepository = koinInject()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val viewerState by viewModel.viewerState.collectAsStateWithLifecycle()
    val presenterState by viewModel.presenterState.collectAsStateWithLifecycle()
    val outputSelection by audioRouteRepository.outputDevices.collectAsStateWithLifecycle()
    val audioPlaybackManager: AudioPlaybackManager = koinInject()
    var audioProgress by remember { mutableFloatStateOf(0f) }
    var playingAudioUri by remember { mutableStateOf<String?>(null) }
    val recordingPlaybackTitle = stringResource(Res.string.library_recording_playback_title)

    fun toggleAudio(
        uri: String,
        noteId: Uuid,
    ) {
        if (playingAudioUri == uri) {
            audioPlaybackManager.pausePlayback()
            playingAudioUri = null
        } else {
            audioPlaybackManager.startPlayback(
                uri = uri,
                metadata = AudioPlaybackMetadata(title = recordingPlaybackTitle, noteId = noteId),
                onProgressUpdated = { audioProgress = it },
                onPlaybackCompleted = {
                    audioProgress = 0f
                    playingAudioUri = null
                },
            )
            playingAudioUri = uri
        }
    }

    MediaDetailContent(
        state = uiState,
        viewerState = viewerState,
        presenterState = presenterState,
        outputSelection = outputSelection,
        onOutputDeviceSelected = audioRouteRepository::selectOutputDevice,
        onBack = {
            viewModel.stopPresenting()
            onBack()
        },
        onSelectMedia = viewModel::selectMedia,
        onNavigateToJournal = onNavigateToJournal,
        onShare = onShare,
        onMakeSticker = onMakeSticker,
        onStartPresenting = viewModel::startPresenting,
        onStopPresenting = viewModel::stopPresenting,
        onPresentItem = viewModel::presentItem,
        audioProgress = audioProgress,
        isAudioPlaying = { it == playingAudioUri },
        onToggleAudio = ::toggleAudio,
        onSeekAudio = { uri, position, duration ->
            if (playingAudioUri == uri && duration > 0L) audioPlaybackManager.seekTo(position)
        },
        modifier = modifier.fillMaxSize(),
    )
}

/**
 * Stateless media detail layout.
 *
 * Photos and videos open in a supporting sheet beside or over the viewer; loading, error, and
 * audio states fill a single panel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaDetailContent(
    state: MediaDetailUiState,
    viewerState: MediaViewerState = MediaViewerState(),
    presenterState: PresenterState = PresenterState(),
    outputSelection: MediaDeviceSelectionUiState = defaultLibraryOutputSelection(),
    onOutputDeviceSelected: (String) -> Unit = {},
    onBack: () -> Unit,
    onSelectMedia: (Int) -> Unit = {},
    onNavigateToJournal: (Uuid) -> Unit = {},
    onShare: (String) -> Unit = {},
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
    onStartPresenting: () -> Unit = {},
    onStopPresenting: () -> Unit = {},
    onPresentItem: (Int) -> Unit = {},
    audioProgress: Float = 0f,
    isAudioPlaying: (String) -> Boolean = { false },
    onToggleAudio: (String, Uuid) -> Unit = { _, _ -> },
    onSeekAudio: (String, Float, Long) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    ContentSwap(
        targetState = state,
        modifier = modifier,
        contentKey = { it is MediaDetailUiState.ImageContent || it is MediaDetailUiState.VideoContent },
    ) { shown ->
        when (shown) {
            is MediaDetailUiState.ImageContent -> {
                MediaDetailLayout(
                    mediaRef = shown.mediaRef,
                    isVideo = false,
                    createdAt = shown.createdAt,
                    locationDisplayName = shown.locationDisplayName,
                    journals = shown.journals,
                    exif = shown.exif,
                    viewerState = viewerState,
                    onBack = onBack,
                    onSelectMedia = onSelectMedia,
                    onNavigateToJournal = onNavigateToJournal,
                    onShare = { onShare(shown.mediaRef) },
                    onMakeSticker = onMakeSticker?.let { make -> { make(shown.mediaRef, shown.sourceNoteId) } },
                    presenterState = presenterState,
                    outputSelection = outputSelection,
                    onOutputDeviceSelected = onOutputDeviceSelected,
                    onStartPresenting = onStartPresenting,
                    onStopPresenting = onStopPresenting,
                    onPresentItem = onPresentItem,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            is MediaDetailUiState.VideoContent -> {
                MediaDetailLayout(
                    mediaRef = shown.mediaRef,
                    isVideo = true,
                    createdAt = shown.createdAt,
                    locationDisplayName = shown.locationDisplayName,
                    journals = shown.journals,
                    viewerState = viewerState,
                    onBack = onBack,
                    onSelectMedia = onSelectMedia,
                    onNavigateToJournal = onNavigateToJournal,
                    onShare = { onShare(shown.mediaRef) },
                    presenterState = presenterState,
                    outputSelection = outputSelection,
                    onOutputDeviceSelected = onOutputDeviceSelected,
                    onStartPresenting = onStartPresenting,
                    onStopPresenting = onStopPresenting,
                    onPresentItem = onPresentItem,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            else -> {
                WorkspacePanel(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        PanelHeader(
                            stringResource(Res.string.library_memory_title),
                            actions = {
                                IconButton(onClick = onBack) { Icon(PlatformIcons.back(), stringResource(Res.string.cd_back_to_library)) }
                            },
                        )
                        ContentSwap(
                            targetState = shown,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                            contentKey = { it::class },
                        ) { panelState ->
                            when (panelState) {
                                MediaDetailUiState.Loading -> {
                                    LoadingIndicator(Modifier.loadingDescription())
                                }

                                is MediaDetailUiState.Error -> {
                                    Text(stringResource(panelState.message), Modifier.padding(Spacing.lg))
                                }

                                is MediaDetailUiState.AudioContent -> {
                                    AudioMediaDetailContent(
                                        panelState,
                                        audioProgress,
                                        isAudioPlaying(panelState.mediaRef),
                                        { onToggleAudio(panelState.mediaRef, panelState.mediaId) },
                                        { onSeekAudio(panelState.mediaRef, it, panelState.durationMs) },
                                    )
                                }

                                is MediaDetailUiState.ImageContent,
                                is MediaDetailUiState.VideoContent,
                                -> {}
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioMediaDetailContent(
    state: MediaDetailUiState.AudioContent,
    progress: Float,
    isPlaying: Boolean,
    onToggle: () -> Unit,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = PlatformIcons.audioFile(),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(80.dp),
        )
        Spacer(Modifier.height(Spacing.lg))
        Text(
            stringResource(Res.string.library_audio_recording),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.headingText(),
        )
        Text(
            text = state.createdAt.dateAndClockTime(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.lg))
        PlaybackSlider(
            progress = progress,
            durationMs = state.durationMs,
            onSeek = onSeek,
            modifier = Modifier.fillMaxWidth(0.82f),
        )
        Spacer(Modifier.height(Spacing.md))
        FilledTonalIconButton(onClick = onToggle, modifier = Modifier.size(64.dp)) {
            Icon(
                painter =
                    if (isPlaying) {
                        PlatformIcons.pause()
                    } else {
                        PlatformIcons.play()
                    },
                contentDescription =
                    if (isPlaying) {
                        stringResource(Res.string.cd_pause_audio)
                    } else {
                        stringResource(Res.string.cd_play_audio)
                    },
                modifier = Modifier.size(32.dp),
            )
        }
        Presence(value = state.transcript) { words ->
            Text(
                text = words,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.fillMaxWidth(0.82f).padding(vertical = Spacing.lg),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaDetailLayout(
    mediaRef: String,
    isVideo: Boolean,
    createdAt: Instant,
    locationDisplayName: String? = null,
    journals: List<JournalReference>,
    exif: ExifDisplayData? = null,
    viewerState: MediaViewerState = MediaViewerState(),
    onBack: () -> Unit,
    onSelectMedia: (Int) -> Unit = {},
    onNavigateToJournal: (Uuid) -> Unit = {},
    onShare: () -> Unit = {},
    onMakeSticker: (() -> Unit)? = null,
    presenterState: PresenterState = PresenterState(),
    outputSelection: MediaDeviceSelectionUiState = defaultLibraryOutputSelection(),
    onOutputDeviceSelected: (String) -> Unit = {},
    onStartPresenting: () -> Unit = {},
    onStopPresenting: () -> Unit = {},
    onPresentItem: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var immersive by rememberSaveable { mutableStateOf(false) }
    val stateHolder =
        androidx.compose.runtime.saveable
            .rememberSaveableStateHolder()
    if (immersive) {
        stateHolder.SaveableStateProvider("immersive") {
            CompactMediaDetailViewer(
                mediaRef,
                isVideo,
                createdAt,
                locationDisplayName,
                journals,
                exif,
                viewerState,
                presenterState,
                outputSelection,
                onOutputDeviceSelected,
                onBack = { immersive = false },
                onSelectMedia = onSelectMedia,
                onNavigateToJournal = onNavigateToJournal,
                onShare = onShare,
                onMakeSticker = onMakeSticker,
                onStartPresenting = onStartPresenting,
                onStopPresenting = onStopPresenting,
                onPresentItem = onPresentItem,
                modifier = modifier,
            )
        }
        return
    }
    stateHolder.SaveableStateProvider("workspace") {
        WorkspaceSupportingSheet(
            stringResource(Res.string.library_memory_details),
            modifier,
            focus = {
                Column(Modifier.fillMaxSize()) {
                    PanelHeader(stringResource(Res.string.library_memory_title), actions = {
                        IconButton(onClick = onBack) { Icon(PlatformIcons.back(), stringResource(Res.string.cd_back_to_library)) }
                        Presence(value = onMakeSticker, axis = PresenceAxis.Horizontal) { make ->
                            IconButton(onClick = make, modifier = Modifier.testTag(MAKE_STICKER_HEADER_TAG)) { MakeStickerIcon() }
                        }
                        IconButton(onClick = onShare) { Icon(PlatformIcons.share(), stringResource(Res.string.cd_share_memory)) }
                        IconButton(onClick = { immersive = true }) {
                            Icon(Icons.Default.Fullscreen, stringResource(Res.string.cd_view_full_screen))
                        }
                    })
                    WorkspaceMediaViewer(
                        mediaRef,
                        isVideo,
                        viewerState,
                        onSelectMedia,
                        onBack,
                        { immersive = true },
                        Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            },
            supporting = {
                MediaDetailTabletopControls(
                    createdAt = createdAt,
                    locationDisplayName = locationDisplayName,
                    isVideo = isVideo,
                    journals = journals,
                    exif = exif,
                    presenterState = presenterState,
                    outputSelection = outputSelection,
                    onBack = onBack,
                    onShare = onShare,
                    onMakeSticker = onMakeSticker,
                    onNavigateToJournal = onNavigateToJournal,
                    onOutputDeviceSelected = onOutputDeviceSelected,
                    onStartPresenting = onStartPresenting,
                    onStopPresenting = onStopPresenting,
                    modifier = Modifier.fillMaxSize().padding(Spacing.lg),
                )
            },
        )
    }
}

@Composable
private fun MediaDetailTabletopControls(
    createdAt: Instant,
    locationDisplayName: String?,
    isVideo: Boolean,
    journals: List<JournalReference>,
    exif: ExifDisplayData?,
    presenterState: PresenterState,
    outputSelection: MediaDeviceSelectionUiState,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onNavigateToJournal: (Uuid) -> Unit,
    onOutputDeviceSelected: (String) -> Unit,
    onStartPresenting: () -> Unit,
    onStopPresenting: () -> Unit,
    modifier: Modifier = Modifier,
    onMakeSticker: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(UiRes.string.common_back),
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Presence(visible = presenterState.isExternalDisplayAvailable, axis = PresenceAxis.Horizontal) {
                FilledTonalIconButton(
                    onClick = {
                        if (presenterState.isPresenting) {
                            onStopPresenting()
                        } else {
                            onStartPresenting()
                        }
                    },
                ) {
                    Icon(
                        imageVector =
                            if (presenterState.isPresenting) {
                                Icons.AutoMirrored.Filled.StopScreenShare
                            } else {
                                Icons.AutoMirrored.Filled.ScreenShare
                            },
                        contentDescription =
                            if (presenterState.isPresenting) {
                                stringResource(Res.string.cd_stop_presenting)
                            } else {
                                stringResource(Res.string.cd_present)
                            },
                    )
                }
            }
            Presence(value = onMakeSticker, axis = PresenceAxis.Horizontal) { make ->
                FilledTonalIconButton(onClick = make, modifier = Modifier.testTag(MAKE_STICKER_ACTION_TAG)) { MakeStickerIcon() }
            }
            FilledTonalIconButton(
                onClick = onShare,
                modifier = Modifier.testTag("media_detail_share_action"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = stringResource(UiRes.string.common_share),
                )
            }
        }

        Presence(visible = presenterState.isPresenting && isVideo) {
            ExternalDisplayAudioRouteControl(
                outputSelection = outputSelection,
                onOutputDeviceSelected = onOutputDeviceSelected,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        MetadataContent(
            createdAt = createdAt,
            locationDisplayName = locationDisplayName,
            isVideo = isVideo,
            journals = journals,
            exif = exif,
            onNavigateToJournal = onNavigateToJournal,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactMediaDetailViewer(
    currentMediaRef: String,
    currentIsVideo: Boolean,
    createdAt: Instant,
    locationDisplayName: String?,
    journals: List<JournalReference>,
    exif: ExifDisplayData?,
    viewerState: MediaViewerState,
    presenterState: PresenterState,
    outputSelection: MediaDeviceSelectionUiState,
    onOutputDeviceSelected: (String) -> Unit,
    onBack: () -> Unit,
    onSelectMedia: (Int) -> Unit,
    onNavigateToJournal: (Uuid) -> Unit,
    onShare: () -> Unit,
    onStartPresenting: () -> Unit,
    onStopPresenting: () -> Unit,
    onPresentItem: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onMakeSticker: (() -> Unit)? = null,
) {
    var isChromeVisible by rememberSaveable { mutableStateOf(true) }
    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    val focusRequester = FocusRequester()
    val pagerState =
        rememberPagerState(
            initialPage = viewerState.currentIndex,
            pageCount = { viewerState.mediaItems.size.coerceAtLeast(1) },
        )
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var sheetOffsetPx by remember { mutableFloatStateOf(0f) }
    var isSheetOffsetInitialized by remember { mutableStateOf(false) }
    val isSheetVisible = sheetHeightPx > 0f && sheetOffsetPx < sheetHeightPx

    LaunchedEffect(presenterState.isPresenting) {
        if (presenterState.isPresenting) focusRequester.requestFocus()
    }

    LaunchedEffect(viewerState.currentIndex, viewerState.totalItems) {
        if (viewerState.totalItems > 0 && pagerState.currentPage != viewerState.currentIndex) {
            pagerState.scrollToPage(viewerState.currentIndex)
        }
    }

    LaunchedEffect(pagerState, viewerState.totalItems) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page in viewerState.mediaItems.indices && page != viewerState.currentIndex) {
                isCurrentPageZoomed = false
                onSelectMedia(page)
            }
        }
    }

    fun updateSheetOffset(dragAmount: Float): Boolean {
        if (sheetHeightPx <= 0f) return false
        val newOffset = (sheetOffsetPx + dragAmount).coerceIn(0f, sheetHeightPx)
        if (newOffset == sheetOffsetPx) return false
        sheetOffsetPx = newOffset
        return true
    }

    fun settleSheet() {
        if (sheetHeightPx <= 0f) return
        val shouldExpand = sheetOffsetPx < sheetHeightPx * 0.7f
        sheetOffsetPx = if (shouldExpand) 0f else sheetHeightPx
    }

    val viewerItems =
        if (viewerState.mediaItems.isNotEmpty()) {
            viewerState.mediaItems
        } else {
            listOf(
                MediaViewerItem(
                    uid = Uuid.random(),
                    uri = currentMediaRef,
                    isVideo = currentIsVideo,
                ),
            )
        }

    Box(
        modifier = modifier.fillMaxSize().background(Color.Black),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .then(
                        if (presenterState.isPresenting) {
                            Modifier
                                .focusRequester(focusRequester)
                                .focusable()
                                .onKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                                    when (event.key) {
                                        Key.DirectionRight -> {
                                            val next =
                                                (presenterState.currentIndex + 1)
                                                    .coerceAtMost(presenterState.mediaItems.size - 1)
                                            onPresentItem(next)
                                            true
                                        }

                                        Key.DirectionLeft -> {
                                            val prev =
                                                (presenterState.currentIndex - 1)
                                                    .coerceAtLeast(0)
                                            onPresentItem(prev)
                                            true
                                        }

                                        Key.Escape -> {
                                            onStopPresenting()
                                            true
                                        }

                                        else -> {
                                            false
                                        }
                                    }
                                }
                        } else {
                            Modifier
                        },
                    ),
        ) {
            Presence(visible = presenterState.isPresenting && presenterState.mediaItems.size > 1) {
                PresenterNavigationStrip(
                    items = presenterState.mediaItems,
                    currentIndex = presenterState.currentIndex,
                    onSelectItem = onPresentItem,
                )
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = viewerItems.size > 1 && !isCurrentPageZoomed,
                modifier = Modifier.weight(1f).fillMaxSize(),
            ) { page ->
                val item = viewerItems[page]
                MediaViewerPage(
                    item = item,
                    enableSwipeToDismiss = !isCurrentPageZoomed && !isSheetVisible,
                    onToggleChrome = { isChromeVisible = !isChromeVisible },
                    onZoomChanged = { zoomed ->
                        if (page == pagerState.currentPage) {
                            isCurrentPageZoomed = zoomed
                        }
                    },
                    onSheetDrag = { dragAmount ->
                        if (isCurrentPageZoomed) {
                            false
                        } else {
                            updateSheetOffset(dragAmount)
                        }
                    },
                    onSheetDragEnd = { settleSheet() },
                    onDismiss = onBack,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Presence(visible = presenterState.isPresenting) {
                Column {
                    Presence(visible = currentIsVideo) {
                        ExternalDisplayAudioRouteControl(
                            outputSelection = outputSelection,
                            onOutputDeviceSelected = onOutputDeviceSelected,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Spacing.lg)
                                    .padding(top = Spacing.sm),
                        )
                    }
                    FilledTonalButton(
                        onClick = onStopPresenting,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.StopScreenShare, contentDescription = null)
                        Spacer(
                            modifier = Modifier.size(Spacing.sm),
                        )
                        Text(stringResource(Res.string.library_stop_presenting))
                    }
                }
            }
        }

        Presence(visible = isChromeVisible, modifier = Modifier.align(Alignment.TopCenter)) {
            TopAppBar(
                title = {},
                navigationIcon = {
                    FilledTonalIconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(UiRes.string.common_back),
                        )
                    }
                },
                actions = {
                    Presence(visible = presenterState.isExternalDisplayAvailable, axis = PresenceAxis.Horizontal) {
                        FilledTonalIconButton(
                            onClick = {
                                if (presenterState.isPresenting) {
                                    onStopPresenting()
                                } else {
                                    onStartPresenting()
                                }
                            },
                        ) {
                            Icon(
                                imageVector =
                                    if (presenterState.isPresenting) {
                                        Icons.AutoMirrored.Filled.StopScreenShare
                                    } else {
                                        Icons.AutoMirrored.Filled.ScreenShare
                                    },
                                contentDescription =
                                    if (presenterState.isPresenting) {
                                        stringResource(Res.string.cd_stop_presenting)
                                    } else {
                                        stringResource(Res.string.cd_present)
                                    },
                            )
                        }
                    }
                    Presence(value = onMakeSticker, axis = PresenceAxis.Horizontal) { make ->
                        FilledTonalIconButton(onClick = make, modifier = Modifier.testTag(MAKE_STICKER_ACTION_TAG)) { MakeStickerIcon() }
                    }
                    FilledTonalIconButton(
                        onClick = onShare,
                        modifier = Modifier.testTag("media_detail_share_action"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = stringResource(UiRes.string.common_share),
                        )
                    }
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                    ),
            )
        }

        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        val previousHeight = sheetHeightPx
                        sheetHeightPx = size.height.toFloat()
                        if (!isSheetOffsetInitialized) {
                            sheetOffsetPx = sheetHeightPx
                            isSheetOffsetInitialized = true
                        } else if (previousHeight != sheetHeightPx) {
                            sheetOffsetPx =
                                if (isSheetVisible) {
                                    0f
                                } else {
                                    sheetHeightPx
                                }
                        }
                    }.graphicsLayer {
                        translationY = sheetOffsetPx
                    }.clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    ),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.lg)
                        .padding(bottom = Spacing.xl),
            ) {
                SheetHandle()
                MetadataContent(
                    createdAt = createdAt,
                    locationDisplayName = locationDisplayName,
                    isVideo = currentIsVideo,
                    journals = journals,
                    exif = exif,
                    onNavigateToJournal = onNavigateToJournal,
                )
            }
        }
    }
}

@Composable
private fun ExternalDisplayAudioRouteControl(
    outputSelection: MediaDeviceSelectionUiState,
    onOutputDeviceSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = PresenceArrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(Res.string.library_external_display_audio),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MediaDeviceSelector(
            selection = outputSelection,
            onDeviceSelected = onOutputDeviceSelected,
            label = stringResource(Res.string.library_audio_output),
            modifier = Modifier.fillMaxWidth(),
        )
        Presence(visible = !outputSelection.isSelectionControllable) {
            Text(
                text = stringResource(Res.string.library_managed_by_android),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun defaultLibraryOutputSelection(): MediaDeviceSelectionUiState =
    systemControlledSelection(
        MediaDeviceKind.AUDIO_OUTPUT,
    )

/** What a screen reader says for this item: its kind, the person's words for it, and when it was taken. */
@Composable
private fun MediaViewerItem.description(): String =
    listOfNotNull(
        stringResource(
            when {
                isAudio -> Res.string.library_audio_recording
                isVideo -> Res.string.cd_library_video_badge
                else -> Res.string.cd_library_photo_full
            },
        ),
        spokenMediaWords(altText, caption).ifEmpty { null },
        capturedAt?.dateAndClockTime(),
    ).joinToString(", ")

@Composable
private fun MediaViewerPage(
    item: MediaViewerItem,
    enableSwipeToDismiss: Boolean,
    onToggleChrome: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onSheetDrag: (Float) -> Boolean,
    onSheetDragEnd: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DismissibleMediaSurface(
        enabled = enableSwipeToDismiss,
        onSheetDrag = onSheetDrag,
        onSheetDragEnd = onSheetDragEnd,
        onDismiss = onDismiss,
        modifier = modifier,
    ) { surfaceModifier ->
        Box(
            modifier = surfaceModifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            ContentSwap(
                targetState = item.isVideo,
                contentAlignment = Alignment.Center,
            ) { isVideo ->
                if (isVideo) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .pointerInput(item.uid) {
                                    detectTapGestures(onTap = { onToggleChrome() })
                                },
                        contentAlignment = Alignment.Center,
                    ) {
                        MediaContent(
                            mediaRef = item.uri,
                            isVideo = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    LaunchedEffect(item.uid) {
                        onZoomChanged(false)
                    }
                } else {
                    ZoomableMediaImage(
                        mediaRef = item.uri,
                        contentDescription = item.description(),
                        onTap = onToggleChrome,
                        onZoomChanged = onZoomChanged,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DismissibleMediaSurface(
    enabled: Boolean,
    onSheetDrag: (Float) -> Boolean,
    onSheetDragEnd: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var containerHeight by remember { mutableIntStateOf(1) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    content(
        modifier
            .onSizeChanged { containerHeight = it.height.coerceAtLeast(1) }
            .graphicsLayer {
                translationY = offsetY
                val progress = (offsetY / containerHeight.toFloat()).coerceIn(0f, 1f)
                alpha = 1f - (progress * 0.35f)
                val scale = 1f - (progress * 0.08f)
                scaleX = scale
                scaleY = scale
            }.pointerInput(enabled) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        onSheetDragEnd()
                        scope.launch {
                            if (enabled && offsetY > containerHeight * 0.18f) {
                                onDismiss()
                            } else {
                                offsetY = 0f
                            }
                        }
                    },
                    onDragCancel = {
                        onSheetDragEnd()
                        scope.launch { offsetY = 0f }
                    },
                ) { change, dragAmount ->
                    if (onSheetDrag(dragAmount)) {
                        change.consume()
                        return@detectVerticalDragGestures
                    }
                    if (!enabled) return@detectVerticalDragGestures
                    val newOffset = (offsetY + dragAmount).coerceAtLeast(0f)
                    if (newOffset != offsetY) {
                        change.consume()
                        offsetY = newOffset
                    }
                }
            },
    )
}

@Composable
private fun ZoomableMediaImage(
    mediaRef: String,
    contentDescription: String,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember(mediaRef) { mutableFloatStateOf(1f) }
    var offset by remember(mediaRef) { mutableStateOf(Offset.Zero) }
    var containerSize by remember(mediaRef) { mutableStateOf(IntSize.Zero) }
    val transformableState =
        rememberTransformableState { _, zoomChange, panChange, _ ->
            val newScale = (scale * zoomChange).coerceIn(1f, 4f)
            scale = newScale
            offset =
                if (newScale <= 1f) {
                    Offset.Zero
                } else {
                    clampImageOffset(
                        offset = offset + panChange,
                        containerSize = containerSize,
                        scale = newScale,
                    )
                }
            onZoomChanged(newScale > 1f)
        }

    fun toggleZoom(center: Offset) {
        val zoomingIn = scale <= 1f
        scale = if (zoomingIn) 2.5f else 1f
        offset = if (zoomingIn) doubleTapImageOffset(tapOffset = center, containerSize = containerSize, scale = scale) else Offset.Zero
        onZoomChanged(zoomingIn)
    }

    Box(modifier) {
        AsyncImage(
            model = mediaRef,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier =
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { containerSize = it }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }.transformable(
                        state = transformableState,
                        canPan = { scale > 1f },
                    ).pointerInput(mediaRef) {
                        detectTapGestures(
                            onTap = { onTap() },
                            onDoubleTap = ::toggleZoom,
                        )
                    },
        )
        // Pinching and double tapping are hard or impossible for some people.
        FilledTonalIconButton(
            onClick = { toggleZoom(Offset(containerSize.width / 2f, containerSize.height / 2f)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.md),
        ) {
            Icon(
                imageVector = if (scale > 1f) Icons.Filled.ZoomOut else Icons.Filled.ZoomIn,
                contentDescription = stringResource(if (scale > 1f) Res.string.cd_zoom_out else Res.string.cd_zoom_in),
            )
        }
    }

    LaunchedEffect(mediaRef) {
        onZoomChanged(false)
    }
}

@Composable
private fun SheetHandle() {
    Box(
        modifier =
            Modifier
                .padding(top = Spacing.sm, bottom = Spacing.md)
                .size(width = 36.dp, height = 4.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)),
    )
}

@Composable
private fun PresenterNavigationStrip(
    items: List<PresenterMediaItem>,
    currentIndex: Int,
    onSelectItem: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = Spacing.md),
        ) {
            val thumbnailShape = RoundedCornerShape(6.dp)
            items.forEachIndexed { index, item ->
                item(key = item.uid) {
                    val isSelected = index == currentIndex
                    Box(
                        modifier =
                            Modifier
                                .size(if (isSelected) 56.dp else 48.dp)
                                .clip(thumbnailShape)
                                .then(
                                    if (isSelected) {
                                        Modifier.border(
                                            2.dp,
                                            MaterialTheme.colorScheme.primary,
                                            thumbnailShape,
                                        )
                                    } else {
                                        Modifier
                                    },
                                ).selectable(selected = isSelected, role = Role.Button) { onSelectItem(index) },
                    ) {
                        AsyncImage(
                            model = item.uri,
                            contentDescription = item.description(),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkspaceMediaViewer(
    mediaRef: String,
    isVideo: Boolean,
    state: MediaViewerState,
    onSelect: (Int) -> Unit,
    onBack: () -> Unit,
    onImmersive: () -> Unit,
    modifier: Modifier,
) {
    val items = state.mediaItems.ifEmpty { listOf(MediaViewerItem(Uuid.parse("00000000-0000-0000-0000-000000000000"), mediaRef, isVideo)) }
    val pager = rememberPagerState(initialPage = state.currentIndex.coerceIn(items.indices), pageCount = { items.size })
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(state.currentIndex) {
        if (state.currentIndex in items.indices &&
            state.currentIndex != pager.currentPage
        ) {
            pager.scrollToPage(state.currentIndex)
        }
    }
    val currentIndex by rememberUpdatedState(state.currentIndex)
    val selectCurrent by rememberUpdatedState(onSelect)
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { if (it != currentIndex) selectCurrent(it) } }
    HorizontalPager(pager, modifier, userScrollEnabled = !zoomed) { page ->
        MediaViewerPage(
            items[page],
            enableSwipeToDismiss = false,
            onToggleChrome = onImmersive,
            onZoomChanged = { zoomed = it },
            onSheetDrag = { false },
            onSheetDragEnd = {},
            onDismiss = onBack,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun MediaContent(
    mediaRef: String,
    isVideo: Boolean,
    modifier: Modifier = Modifier,
) {
    ContentSwap(
        targetState = isVideo,
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) { showVideo ->
        if (showVideo) {
            VideoPlayerContent(
                uri = mediaRef,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            AsyncImage(
                model = mediaRef,
                contentDescription = stringResource(Res.string.cd_library_photo_full),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MetadataContent(
    createdAt: Instant,
    locationDisplayName: String? = null,
    isVideo: Boolean,
    journals: List<JournalReference> = emptyList(),
    exif: ExifDisplayData? = null,
    onNavigateToJournal: (Uuid) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg),
    ) {
        Text(
            text = stringResource(Res.string.library_details_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.headingText(),
        )

        // Date
        MetadataRow(
            icon = { Icon(Icons.Filled.CalendarMonth, contentDescription = null) },
            label = stringResource(Res.string.library_metadata_captured),
            value = createdAt.dateAndClockTime(),
        )

        // Type
        MetadataRow(
            icon = {
                Icon(
                    if (isVideo) Icons.Filled.Videocam else Icons.Filled.Image,
                    contentDescription = null,
                )
            },
            label = stringResource(Res.string.library_metadata_type),
            value =
                if (isVideo) {
                    stringResource(Res.string.library_metadata_type_video)
                } else {
                    stringResource(Res.string.library_metadata_type_photo)
                },
        )

        // Location
        Presence(value = locationDisplayName) { name ->
            MetadataRow(
                icon = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
                label = stringResource(Res.string.library_metadata_location),
                value = name,
            )
        }

        // Camera info
        val cameraSummary =
            exif?.let { data ->
                val cameraName =
                    listOfNotNull(data.cameraMake, data.cameraModel)
                        .joinToString(" ")
                        .ifEmpty { null }
                val settings =
                    listOfNotNull(
                        data.aperture?.let { "f/$it" },
                        data.shutterSpeed,
                        data.iso?.let { "ISO $it" },
                        data.focalLength?.let { "${it}mm" },
                    ).joinToString("  ·  ")
                listOfNotNull(cameraName, settings.ifEmpty { null }).joinToString("\n").ifEmpty { null }
            }
        Presence(value = cameraSummary) { summary ->
            MetadataRow(
                icon = { Icon(Icons.Filled.CameraAlt, contentDescription = null) },
                label = stringResource(Res.string.library_metadata_camera),
                value = summary,
            )
        }

        // Appears in journals
        Presence(value = journals.takeIf { it.isNotEmpty() }) { shownJournals ->
            AppearsInSection(
                journals = shownJournals,
                onNavigateToJournal = onNavigateToJournal,
            )
        }
    }
}

@Composable
private fun AppearsInSection(
    journals: List<JournalReference>,
    onNavigateToJournal: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = stringResource(Res.string.library_appears_in),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.headingText(),
        )
        journals.forEach { journal ->
            TextButton(onClick = { onNavigateToJournal(journal.id) }) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Book,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(text = journal.title)
                }
            }
        }
    }
}

@Composable
private fun MetadataRow(
    icon: @Composable () -> Unit,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.size(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

private fun clampImageOffset(
    offset: Offset,
    containerSize: IntSize,
    scale: Float,
): Offset {
    if (containerSize == IntSize.Zero || scale <= 1f) return Offset.Zero

    val maxX = (containerSize.width * (scale - 1f)) / 2f
    val maxY = (containerSize.height * (scale - 1f)) / 2f
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY),
    )
}

private fun doubleTapImageOffset(
    tapOffset: Offset,
    containerSize: IntSize,
    scale: Float,
): Offset {
    if (containerSize == IntSize.Zero || scale <= 1f) return Offset.Zero

    val center =
        Offset(
            x = containerSize.width / 2f,
            y = containerSize.height / 2f,
        )
    val targetOffset = (center - tapOffset) * (scale - 1f)
    return clampImageOffset(
        offset = targetOffset,
        containerSize = containerSize,
        scale = scale,
    )
}
