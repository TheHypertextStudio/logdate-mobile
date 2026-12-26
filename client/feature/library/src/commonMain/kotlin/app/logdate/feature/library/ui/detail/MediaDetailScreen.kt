@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.library.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.media.audio.AudioPlaybackManager
import app.logdate.client.media.audio.AudioPlaybackMetadata
import app.logdate.client.media.device.AudioRouteRepository
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.feature.library.ui.arrange.LocalHandwrittenPages
import app.logdate.shared.model.stickers.Sticker
import app.logdate.ui.adaptive.ActivityRouteFrame
import app.logdate.ui.audio.PlayPauseButton
import app.logdate.ui.audio.PlayPauseButtonSize
import app.logdate.ui.audio.rememberSoundTitle
import app.logdate.ui.audio.rememberWaveform
import app.logdate.ui.audio.waveform.SoundScrubber
import app.logdate.ui.audio.waveform.SoundWaveformDefaults
import app.logdate.ui.common.formatting.dateAndClockTime
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.media.formatPlaybackTime
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import app.logdate.ui.workspace.WorkspacePanel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.cd_back_to_library
import logdate.client.feature.library.generated.resources.library_audio_recording
import logdate.client.feature.library.generated.resources.library_open_day
import logdate.client.feature.library.generated.resources.library_problem_share
import logdate.client.feature.library.generated.resources.library_recording_playback_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

/**
 * Loads a photo, video or recording from the Library by its id and shows it with its details.
 *
 * @param onOpenDay opens the day it was taken in Timeline.
 * @param besideGrid whether it sits in a panel beside the Library's grid.
 * @param followsGrid whether it was opened from the grid, so the next item is the next one there.
 * @param selectedId what the Library's grid says is open. Changing it shows that item instead.
 * @param onShown called with the item on screen each time it changes, so the grid can mark it.
 * @param onFullScreen offered beside the grid, to give the item on screen the whole screen.
 * @param onPrintPhoto starts a printed postcard from the photo at a reference, taken on a day. Null while it isn't offered.
 */
@Composable
fun MediaDetailScreen(
    mediaId: Uuid,
    onBack: () -> Unit,
    onNavigateToJournal: (Uuid) -> Unit = {},
    onOpenDay: ((LocalDate) -> Unit)? = null,
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
    modifier: Modifier = Modifier,
    besideGrid: Boolean = false,
    followsGrid: Boolean = false,
    selectedId: Uuid? = null,
    onShown: (Uuid) -> Unit = {},
    onFullScreen: ((Uuid) -> Unit)? = null,
    onPrintPhoto: ((String, LocalDate?) -> Unit)? = null,
    viewModel: MediaDetailViewModel =
        koinViewModel(
            parameters = { parametersOf(mediaId, followsGrid) },
        ),
) {
    val audioRouteRepository: AudioRouteRepository = koinInject()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val viewerState by viewModel.viewerState.collectAsStateWithLifecycle()
    val presenterState by viewModel.presenterState.collectAsStateWithLifecycle()
    val shareFailed by viewModel.shareFailed.collectAsStateWithLifecycle()
    val shownId by viewModel.shownId.collectAsStateWithLifecycle()
    val outputSelection by audioRouteRepository.outputDevices.collectAsStateWithLifecycle()
    val audioPlaybackManager: AudioPlaybackManager = koinInject()
    var audioProgress by remember { mutableFloatStateOf(0f) }
    var playingAudioUri by remember { mutableStateOf<String?>(null) }
    val recordingPlaybackTitle = stringResource(Res.string.library_recording_playback_title)
    KeepGridInStep(viewModel.shownId, selectedId, viewModel::show, onShown)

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

    CompositionLocalProvider(LocalHandwrittenPages provides viewModel.handwrittenPages) {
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
            onOpenDay = onOpenDay,
            onShare = if (viewModel.canShare) viewModel::share else null,
            onShareSticker = if (viewModel.canShare) viewModel::shareSticker else null,
            onOpenStickerSource = viewModel::show,
            onMakeSticker = onMakeSticker,
            onFullScreen = onFullScreen?.let { open -> { open(shownId) } },
            onPrintPhoto = onPrintPhoto,
            problem = if (shareFailed) stringResource(Res.string.library_problem_share) else null,
            besideGrid = besideGrid,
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
}

/**
 * Shows the item chosen in the grid, and tells the grid when the open item changes here.
 *
 * Only changes are reported. The grid's choice may have moved on while this was off screen, and it wins.
 */
@Composable
internal fun KeepGridInStep(
    shown: StateFlow<Uuid>,
    chosen: Uuid?,
    show: (Uuid) -> Unit,
    onShown: (Uuid) -> Unit,
) {
    val report by rememberUpdatedState(onShown)
    LaunchedEffect(chosen) { chosen?.let(show) }
    LaunchedEffect(shown) { shown.drop(1).collect { report(it) } }
}

/**
 * Shows an open photo, video or recording from its state.
 *
 * Photos, videos, handwriting and stickers are drawn by [OpenMediaScreen]. A recording, and the message when nothing could
 * be opened, fill a panel.
 *
 * @param onShare shares the file at the given reference. Null where this device can't share files.
 * @param onShareSticker shares a picture of a sticker. Null where this device can't share files.
 * @param onOpenStickerSource shows the photo or video that a sticker was cut from.
 * @param onMakeSticker makes a sticker from a photo and the note it belongs to. Null hides the action.
 * @param problem why the last action did not work, and what to do about it.
 */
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
    onOpenDay: ((LocalDate) -> Unit)? = null,
    onShare: ((String) -> Unit)? = null,
    onShareSticker: ((Sticker) -> Unit)? = null,
    onOpenStickerSource: ((Uuid) -> Unit)? = null,
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
    onFullScreen: (() -> Unit)? = null,
    onPrintPhoto: ((String, LocalDate?) -> Unit)? = null,
    problem: String? = null,
    besideGrid: Boolean = false,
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
        contentKey = { if (it.openItem() != null) FILLS_PAGE else it::class },
    ) { shown ->
        val openItem = shown.openItem()
        if (openItem != null) {
            OpenMediaScreen(
                details = shown.details(),
                actions =
                    OpenMediaActions(
                        onBack = onBack,
                        onOpenJournal = onNavigateToJournal,
                        onOpenDay = onOpenDay,
                        onShare =
                            if (openItem.sticker != null) {
                                onShareSticker?.let { share -> { share(openItem.sticker) } }
                            } else {
                                onShare.takeIf { openItem.hasFile }?.let { share -> { share(openItem.uri) } }
                            },
                        onOpenStickerSource = onOpenStickerSource.forSticker(shown),
                        onMakeSticker = onMakeSticker.forPhoto(shown),
                        onFullScreen = onFullScreen,
                        onPrint =
                            onPrintPhoto?.takeIf { openItem.hasFile && !openItem.isVideo }?.let { print ->
                                { print(openItem.uri, openItem.capturedAt?.toLocalDateTime(TimeZone.currentSystemDefault())?.date) }
                            },
                    ),
                items = viewerState.mediaItems.ifEmpty { listOf(openItem) },
                currentIndex = viewerState.currentIndex,
                onSelect = onSelectMedia,
                besideGrid = besideGrid,
                problem = problem,
                presenter =
                    OpenMediaPresenter(
                        // Another screen can't show handwriting or stickers yet, so starting there is not offered.
                        state =
                            presenterState.copy(
                                isExternalDisplayAvailable =
                                    presenterState.isExternalDisplayAvailable && (presenterState.isPresenting || openItem.hasFile),
                            ),
                        outputSelection = outputSelection,
                        onOutputDeviceSelected = onOutputDeviceSelected,
                        onStart = onStartPresenting,
                        onStop = onStopPresenting,
                        onPresentItem = onPresentItem,
                    ),
            )
        } else if (shown is MediaDetailUiState.AudioContent) {
            MediaPanel(besideGrid, onBack) {
                AudioMediaDetailContent(
                    state = shown,
                    progress = audioProgress,
                    isPlaying = isAudioPlaying(shown.mediaRef),
                    onToggle = { onToggleAudio(shown.mediaRef, shown.mediaId) },
                    onSeek = { onSeekAudio(shown.mediaRef, it, shown.durationMs) },
                    onOpenDay = onOpenDay,
                )
            }
        } else if (shown is MediaDetailUiState.Error) {
            MediaPanel(besideGrid, onBack) { Text(stringResource(shown.message), Modifier.padding(Spacing.lg)) }
        } else {
            MediaLoading(besideGrid)
        }
    }
}

/** Makes a sticker from the open photo. Null for anything that isn't one. */
private fun ((String, Uuid?) -> Unit)?.forPhoto(state: MediaDetailUiState): (() -> Unit)? =
    (state as? MediaDetailUiState.ImageContent)?.let { photo -> this?.let { make -> { make(photo.mediaRef, photo.sourceNoteId) } } }

/** Opens what the open sticker was cut from. Null for anything else, and once that photo or video is gone. */
private fun ((Uuid) -> Unit)?.forSticker(state: MediaDetailUiState): OpenStickerSource? {
    val open = this ?: return null
    val source = (state as? MediaDetailUiState.StickerContent)?.source ?: return null
    return OpenStickerSource(source.isVideo) { open(source.id) }
}

/** Most of what opens is a photo, so a page that is still loading is as dark as one. */
@Composable
private fun MediaLoading(besideGrid: Boolean) {
    PanelWhen(besideGrid) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim), contentAlignment = Alignment.Center) {
            LoadingIndicator(Modifier.loadingDescription())
        }
    }
}

/** Whether it is a file that can be handed over as it is. */
private val MediaViewerItem.hasFile: Boolean get() = uri.isNotEmpty()

/** The photo, video, handwritten page or sticker this shows, for when the Library's other items have not loaded. Null for anything else. */
private fun MediaDetailUiState.openItem(): MediaViewerItem? =
    when (this) {
        is MediaDetailUiState.ImageContent -> {
            MediaViewerItem(mediaId, mediaRef, isVideo = false, capturedAt = createdAt)
        }

        is MediaDetailUiState.VideoContent -> {
            MediaViewerItem(mediaId, mediaRef, isVideo = true, capturedAt = createdAt)
        }

        is MediaDetailUiState.HandwritingContent -> {
            MediaViewerItem(
                mediaId,
                uri = "",
                isVideo = false,
                capturedAt = createdAt,
                isHandwriting = true,
            )
        }

        is MediaDetailUiState.StickerContent -> {
            MediaViewerItem(sticker.id, uri = "", isVideo = false, capturedAt = sticker.createdAt, sticker = sticker)
        }

        else -> {
            null
        }
    }

private fun MediaDetailUiState.details(): OpenMediaDetails =
    when (this) {
        is MediaDetailUiState.ImageContent -> OpenMediaDetails(false, createdAt, locationDisplayName, journals, exif)
        is MediaDetailUiState.VideoContent -> OpenMediaDetails(true, createdAt, locationDisplayName, journals)
        is MediaDetailUiState.HandwritingContent -> OpenMediaDetails(false, createdAt, locationDisplayName, journals, isHandwriting = true)
        is MediaDetailUiState.StickerContent -> OpenMediaDetails(false, sticker.createdAt, locationDisplayName, isSticker = true)
        else -> error("Only what fills the page has details")
    }

/** A panel with a way back, for what is not a picture. */
@Composable
private fun MediaPanel(
    besideGrid: Boolean,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val panel: @Composable () -> Unit = {
        WorkspacePanel(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                IconButton(onClick = onBack, modifier = Modifier.padding(Spacing.sm)) {
                    Icon(PlatformIcons.back(), stringResource(Res.string.cd_back_to_library))
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { content() }
            }
        }
    }
    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (besideGrid) panel() else ActivityRouteFrame(content = panel)
}

@Composable
private fun AudioMediaDetailContent(
    state: MediaDetailUiState.AudioContent,
    progress: Float,
    isPlaying: Boolean,
    onToggle: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenDay: ((LocalDate) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            rememberSoundTitle(state.mediaId).takeIf { state.transcript == null } ?: stringResource(Res.string.library_audio_recording),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.headingText(),
        )
        DayLink(
            text = state.createdAt.dateAndClockTime(),
            ink = MaterialTheme.colorScheme.onSurfaceVariant,
            onClick =
                onOpenDay?.let { open ->
                    { open(state.createdAt.toLocalDateTime(TimeZone.currentSystemDefault()).date) }
                },
            clickLabel = stringResource(Res.string.library_open_day),
        )
        Spacer(Modifier.height(Spacing.lg))
        SoundScrubber(
            amplitudes = rememberWaveform(state.mediaRef, state.durationMs),
            progress = progress,
            durationMs = state.durationMs,
            onSeek = onSeek,
            isPlaying = isPlaying,
            beadWidth = SoundWaveformDefaults.LargeBeadWidth,
            modifier = Modifier.widthIn(max = RecordingMaxWidth).fillMaxWidth().height(144.dp),
        )
        // The waveform already says both times.
        Row(
            modifier = Modifier.widthIn(max = RecordingMaxWidth).fillMaxWidth().clearAndSetSemantics { },
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatPlaybackTime((progress * state.durationMs).toLong()), style = MaterialTheme.typography.labelLarge)
            Text(formatPlaybackTime(state.durationMs), style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(Spacing.lg))
        PlayPauseButton(isPlaying = isPlaying, onClick = onToggle, size = PlayPauseButtonSize.Large)
        Presence(value = state.transcript) { words ->
            Text(
                text = words,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.widthIn(max = RecordingMaxWidth).fillMaxWidth().padding(vertical = Spacing.lg),
            )
        }
    }
}

private val RecordingMaxWidth = 560.dp

private const val FILLS_PAGE = "fills-page"
