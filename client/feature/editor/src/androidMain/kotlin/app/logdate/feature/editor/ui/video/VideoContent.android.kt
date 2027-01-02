@file:kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.video

import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.logdate.client.media.device.AudioRouteRepository
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.media.storage.playableUri
import app.logdate.client.media.video.ExoPlayerPool
import app.logdate.client.media.video.VideoCaptionState
import app.logdate.client.media.video.VideoCaptions
import app.logdate.feature.editor.ui.common.findActivity
import app.logdate.ui.common.clickableButton
import app.logdate.ui.media.MediaDeviceSelector
import app.logdate.ui.media.rememberAutoHidingControls
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.rememberScreenReaderActive
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaScrim
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.video.videoFramePercent
import io.github.aakira.napier.Napier
import kotlinx.coroutines.delay
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.audio_output
import logdate.client.feature.editor.generated.resources.enter_picture_in_picture
import logdate.client.feature.editor.generated.resources.play_video
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private const val POSITION_POLL_MS = 250L

/** How long "No speech in this video" stays up. */
private const val NOTICE_MS = 4_000L

object VideoPlayerTags {
    const val ROOT = "VideoPlayer"
    const val PLAY_SURFACE = "VideoPlayer.PlaySurface"
    const val CONTROLS = "VideoPlayer.Controls"
    const val PLAYER_VIEW = "VideoPlayer.PlayerView"
    const val PIP_BUTTON = "VideoPlayer.PictureInPicture"
    const val STATE_PLAYING = "Playing"
    const val STATE_PAUSED = "Paused"
}

/**
 * Android implementation of video player content.
 * Uses ExoPlayer for production-quality video playback with proper lifecycle management.
 * Shows a thumbnail with play button when paused, transitions to full player on play.
 */
@Suppress("ktlint:standard:function-naming")
@OptIn(UnstableApi::class)
@Composable
actual fun VideoPlayerContent(
    uri: String,
    modifier: Modifier,
) {
    @StaticBranch(StaticBranchReason.Inspection)
    if (LocalInspectionMode.current) {
        PreviewVideoPlayerContent(
            previewThumbnailModel = uri,
            modifier = modifier,
        )
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val exoPlayerPool: ExoPlayerPool = koinInject()
    val mediaFiles: MediaFileResolver = koinInject()
    val audioRouteRepository: AudioRouteRepository = koinInject()
    val outputSelection by audioRouteRepository.outputDevices.collectAsState()

    var isPlaying by remember { mutableStateOf(false) }
    var showThumbnail by remember { mutableStateOf(true) }
    var isMuted by remember(uri) { mutableStateOf(false) }
    var positionMs by remember(uri) { mutableLongStateOf(0L) }
    var durationMs by remember(uri) { mutableLongStateOf(0L) }
    // Default to a landscape frame while metadata loads; the player updates this
    // as soon as it knows the real dimensions so portrait videos don't get
    // cropped into a 16:9 box.
    var videoAspectRatio by remember { mutableStateOf(DEFAULT_VIDEO_ASPECT_RATIO) }
    val pipAspectRatio = remember(videoAspectRatio) { videoAspectRatio.toPictureInPictureRatio() }

    // Acquire a warm player from the pool instead of rebuilding renderers on
    // every video tile that scrolls into view. The pool also wires the shared
    // disk cache so a video the user already opened once replays instantly.
    val exoPlayer =
        remember(uri) {
            exoPlayerPool.acquire().apply {
                setMediaItem(MediaItem.fromUri(mediaFiles.playableUri(uri)))
                prepare()
                playWhenReady = false
                addListener(
                    object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            when (playbackState) {
                                Player.STATE_ENDED -> {
                                    seekTo(0)
                                    pause()
                                    isPlaying = false
                                    showThumbnail = true
                                }

                                Player.STATE_READY -> {
                                    if (isPlaying) {
                                        showThumbnail = false
                                    }
                                }
                            }
                        }

                        override fun onIsPlayingChanged(playing: Boolean) {
                            isPlaying = playing
                            if (playing) {
                                showThumbnail = false
                            }
                        }

                        override fun onVideoSizeChanged(videoSize: VideoSize) {
                            videoAspectRatio = videoSize.toAspectRatioOrDefault()
                        }
                    },
                )
            }
        }

    val videoCaptions: VideoCaptions = koinInject()
    val accessibilityManager = LocalAccessibilityManager.current
    val phoneCaptions = rememberPhoneCaptionPreference()
    val captionsChoice by videoCaptions.shown.collectAsState()
    val captionsShown = captionsChoice ?: phoneCaptions.enabled
    var opened by remember(uri) { mutableStateOf(false) }
    var captionAttempt by remember(uri) { mutableIntStateOf(0) }
    // Captions are written once someone plays the clip, never for clips that only scroll past.
    val captionState by
        produceState<VideoCaptionState>(VideoCaptionState.Off, uri, captionsShown, opened, captionAttempt) {
            if (captionsShown && opened) {
                value = VideoCaptionState.Writing
                value = videoCaptions.captionsFor(uri)
                if (value == VideoCaptionState.NoSpeech) {
                    delay(accessibilityManager?.calculateRecommendedTimeoutMillis(NOTICE_MS, containsText = true) ?: NOTICE_MS)
                    value = VideoCaptionState.Off
                }
            } else {
                value = VideoCaptionState.Off
            }
        }

    LaunchedEffect(exoPlayer, isPlaying) {
        if (isPlaying) opened = true
        while (isPlaying) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            delay(POSITION_POLL_MS)
        }
    }

    DisposableEffect(lifecycleOwner, activity, exoPlayer, pipAspectRatio) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> {
                        if (!keepVideoVisibleWhilePaused(activity, exoPlayer, pipAspectRatio)) {
                            exoPlayer.pause()
                        }
                    }

                    Lifecycle.Event.ON_STOP -> {
                        if (activity?.isInPictureInPictureMode != true) {
                            exoPlayer.pause()
                        }
                    }

                    else -> {}
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            // The next video gets this player with its sound on.
            exoPlayer.volume = 1f
            exoPlayerPool.release(exoPlayer)
        }
    }

    DisposableEffect(activity, isPlaying, pipAspectRatio) {
        updateVideoPictureInPictureParams(
            activity = activity,
            aspectRatio = pipAspectRatio,
            autoEnterEnabled = isPlaying,
        )

        onDispose {
            updateVideoPictureInPictureParams(
                activity = activity,
                aspectRatio = pipAspectRatio,
                autoEnterEnabled = false,
            )
        }
    }

    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .aspectRatio(videoAspectRatio)
                .testTag(VideoPlayerTags.ROOT)
                .semantics {
                    stateDescription =
                        if (isPlaying) {
                            VideoPlayerTags.STATE_PLAYING
                        } else {
                            VideoPlayerTags.STATE_PAUSED
                        }
                },
    ) {
        // ExoPlayer view - always present for seamless playback
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    // FIT keeps the whole frame on screen; ZOOM would center-crop
                    // and chop the top and bottom off a portrait video.
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams =
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                }
            },
            modifier =
                Modifier
                    .fillMaxSize()
                    .testTag(VideoPlayerTags.PLAYER_VIEW),
        )

        // Thumbnail overlay - shown when not playing
        ContentSwap(targetState = showThumbnail, modifier = Modifier.fillMaxSize()) { thumbnailShown ->
            if (thumbnailShown) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .testTag(VideoPlayerTags.PLAY_SURFACE)
                            .clickableButton {
                                showThumbnail = false
                                exoPlayer.play()
                            },
                ) {
                    AsyncImage(
                        model =
                            ImageRequest
                                .Builder(LocalPlatformContext.current)
                                .data(uri)
                                .crossfade(true)
                                .videoFramePercent(0.1)
                                .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Play button overlay
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.9f),
                        modifier =
                            Modifier
                                .size(64.dp)
                                .align(Alignment.Center),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = stringResource(Res.string.play_video),
                                modifier = Modifier.size(36.dp),
                                tint = Color.Black,
                            )
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxSize()) {
                    val controls = rememberAutoHidingControls(isPlaying)
                    VideoControls(
                        controls = controls,
                        isPlaying = isPlaying,
                        isMuted = isMuted,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        onPlayPause = { if (isPlaying) exoPlayer.pause() else exoPlayer.play() },
                        onSeek = { target ->
                            positionMs = target
                            exoPlayer.seekTo(target)
                        },
                        onMutedChange = {
                            isMuted = it
                            exoPlayer.volume = if (it) 0f else 1f
                        },
                        captionsShown = captionsShown,
                        onCaptionsShownChange = videoCaptions::show,
                        modifier = Modifier.testTag(VideoPlayerTags.CONTROLS),
                    )
                    // Pushed up by the host's own caption, these would land on the slider. Controls never hide
                    // for a screen reader, which reads both wherever they are drawn.
                    val screenReaderOn by rememberScreenReaderActive()
                    val roomForBoth = LocalVideoPlayerBottomInset.current == 0.dp || screenReaderOn
                    SpokenCaptions(
                        state = if (controls.visible && !roomForBoth) VideoCaptionState.Off else captionState,
                        positionMs = positionMs,
                        onRetry = { captionAttempt++ },
                        look = phoneCaptions.look,
                    )
                }
            }
        }

        VideoTopControls(
            outputSelection = outputSelection,
            onDeviceSelected = audioRouteRepository::selectOutputDevice,
            pictureInPictureAvailable = activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O,
            onPictureInPicture = {
                if (activity != null) {
                    showThumbnail = false
                    exoPlayer.play()
                    enterVideoPictureInPicture(activity = activity, aspectRatio = pipAspectRatio)
                }
            },
            modifier = Modifier.matchParentSize(),
        )
    }
}

/**
 * Where the sound plays and the picture-in-picture button, along the player's top edge.
 *
 * They share one row, so a long device name shortens on a narrow clip instead of running under the
 * buttons, and the row leaves [LocalVideoPlayerTrailingActionInset] to the host's own menu. Both sit
 * on the media shade, which keeps them readable over any picture.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun VideoTopControls(
    outputSelection: MediaDeviceSelectionUiState,
    onDeviceSelected: (String) -> Unit,
    pictureInPictureAvailable: Boolean,
    onPictureInPicture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shade = MaterialTheme.colorScheme.mediaScrim
    val ink = MaterialTheme.colorScheme.onMediaScrim
    Row(
        modifier = modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp + LocalVideoPlayerTrailingActionInset.current),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.weight(1f)) {
            MediaDeviceSelector(
                selection = outputSelection,
                onDeviceSelected = onDeviceSelected,
                label = stringResource(Res.string.audio_output),
                colors =
                    AssistChipDefaults.assistChipColors(
                        containerColor = shade,
                        labelColor = ink,
                        leadingIconContentColor = ink,
                    ),
            )
        }

        @StaticBranch(StaticBranchReason.Platform)
        if (pictureInPictureAvailable) {
            IconButton(
                onClick = onPictureInPicture,
                modifier = Modifier.testTag(VideoPlayerTags.PIP_BUTTON),
                colors = IconButtonDefaults.iconButtonColors(containerColor = shade, contentColor = ink),
            ) {
                Icon(
                    imageVector = Icons.Default.PictureInPictureAlt,
                    contentDescription = stringResource(Res.string.enter_picture_in_picture),
                )
            }
        }
    }
}

/**
 * Default aspect ratio used while the player is still resolving real video
 * dimensions. Landscape 16:9 is a sensible neutral framing for journal videos.
 */
internal const val DEFAULT_VIDEO_ASPECT_RATIO = 16f / 9f

/**
 * Resolves a [VideoSize] to a display-aspect ratio that accounts for any
 * non-square pixels (anamorphic content), falling back to
 * [DEFAULT_VIDEO_ASPECT_RATIO] if dimensions are not yet known.
 */
private fun VideoSize.toAspectRatioOrDefault(): Float {
    if (width <= 0 || height <= 0) return DEFAULT_VIDEO_ASPECT_RATIO
    val displayWidth = width.toFloat() * pixelWidthHeightRatio
    val displayHeight = height.toFloat()
    return if (displayHeight > 0f) displayWidth / displayHeight else DEFAULT_VIDEO_ASPECT_RATIO
}
