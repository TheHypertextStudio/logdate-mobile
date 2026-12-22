@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import app.logdate.client.media.IosMediaManager
import app.logdate.client.media.MediaManager
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.media.storage.playableUrl
import app.logdate.ui.common.AspectRatios
import app.logdate.ui.common.headingText
import app.logdate.ui.media.rememberAutoHidingControls
import app.logdate.ui.motion.ContentSwap
import io.github.aakira.napier.Napier
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.add_a_video_to_your_entry
import logdate.client.feature.editor.generated.resources.choose_from_gallery
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerLayer
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.seekToTime
import platform.AVFoundation.setVolume
import platform.CoreGraphics.CGRectMake
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSURL
import platform.Photos.PHPhotoLibrary
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerConfigurationAssetRepresentationModeCurrent
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIView
import platform.darwin.NSObject

private const val POSITION_POLL_MS = 250L

@Composable
actual fun VideoPlayerContent(
    uri: String,
    modifier: Modifier,
) {
    val mediaFiles = koinInject<MediaFileResolver>()
    val url = remember(uri) { mediaFiles.playableUrl(uri) }
    ContentSwap(targetState = url, contentKey = { it != null }) { playableUrl ->
        if (playableUrl == null) {
            Box(modifier = modifier.background(Color.Black))
        } else {
            PlayableVideoContent(uri = uri, url = playableUrl, modifier = modifier)
        }
    }
}

@Composable
private fun PlayableVideoContent(
    uri: String,
    url: NSURL,
    modifier: Modifier,
) {
    val player: AVPlayer = remember(uri) { AVPlayer(uRL = url) }
    val playerLayer = remember(uri) { AVPlayerLayer.playerLayerWithPlayer(player) }

    var isPlaying by remember(uri) { mutableStateOf(false) }
    var isMuted by remember(uri) { mutableStateOf(false) }
    var positionMs by remember(uri) { mutableLongStateOf(0L) }
    var durationMs by remember(uri) { mutableLongStateOf(0L) }

    // Resolve total duration once the asset loads.
    LaunchedEffect(uri) {
        val asset = AVURLAsset.URLAssetWithURL(url, options = null)
        durationMs = (asset.duration.useContents { value.toDouble() / timescale.toDouble() } * 1000.0).toLong()
    }

    // Poll AVPlayer for current time. Cheaper than addPeriodicTimeObserver for
    // a UI that already recomposes per state change; 250ms keeps the slider
    // smooth without burning the CPU.
    LaunchedEffect(uri, isPlaying) {
        while (isPlaying) {
            positionMs =
                (player.currentTime().useContents { value.toDouble() / timescale.toDouble() } * 1000.0).toLong()
            delay(POSITION_POLL_MS)
        }
    }

    // Pause when the composable leaves to avoid orphan audio.
    DisposableEffect(uri) {
        onDispose {
            player.pause()
        }
    }

    Box(
        modifier =
            modifier
                .aspectRatio(AspectRatios.WIDESCREEN)
                .background(Color.Black),
    ) {
        UIKitView(
            factory = {
                UIView().also { view ->
                    view.backgroundColor = platform.UIKit.UIColor.blackColor
                    view.layer.addSublayer(playerLayer)
                }
            },
            update = { view ->
                view.bounds.useContents {
                    playerLayer.frame = CGRectMake(0.0, 0.0, size.width, size.height)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        VideoControls(
            controls = rememberAutoHidingControls(isPlaying),
            isPlaying = isPlaying,
            isMuted = isMuted,
            positionMs = positionMs,
            durationMs = durationMs,
            onPlayPause = {
                if (isPlaying) player.pause() else player.play()
                isPlaying = !isPlaying
            },
            onSeek = { positionMs = it },
            onSeekFinished = { player.seekToTime(CMTimeMakeWithSeconds(positionMs / 1000.0, preferredTimescale = 600)) },
            onMutedChange = {
                isMuted = it
                player.setVolume(if (isMuted) 0f else 1f)
            },
        )
    }
}

@Composable
actual fun VideoPickerContent(
    onVideoSelected: (uri: String, durationMs: Long) -> Unit,
    modifier: Modifier,
) {
    val coroutineScope = rememberCoroutineScope()
    val mediaManager = koinInject<MediaManager>() as? IosMediaManager
    val mediaFiles = koinInject<MediaFileResolver>()
    var activeDelegate by remember { mutableStateOf<VideoPickerDelegate?>(null) }

    Card(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(AspectRatios.WIDESCREEN),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.VideoLibrary,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(Res.string.add_a_video_to_your_entry),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.headingText(),
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = {
                        val presentingController = topViewController()
                        if (presentingController == null) {
                            Napier.w("Unable to present iOS video picker because no root view controller was found")
                            return@OutlinedButton
                        }

                        val delegate =
                            VideoPickerDelegate(
                                onAssetSelected = { localIdentifier ->
                                    coroutineScope.launch {
                                        val resolvedUri = mediaManager?.resolvePhotoLibraryVideoUri(localIdentifier)
                                        activeDelegate = null
                                        if (resolvedUri != null) {
                                            onVideoSelected(resolvedUri, resolveDurationMs(mediaFiles.playableUrl(resolvedUri)))
                                        }
                                    }
                                },
                                onDismiss = { activeDelegate = null },
                            )
                        activeDelegate = delegate

                        val configuration =
                            PHPickerConfiguration(photoLibrary = PHPhotoLibrary.sharedPhotoLibrary()).apply {
                                selectionLimit = 1
                                filter = PHPickerFilter.videosFilter()
                                preferredAssetRepresentationMode = PHPickerConfigurationAssetRepresentationModeCurrent
                            }
                        PHPickerViewController(configuration = configuration).also { picker ->
                            picker.delegate = delegate
                            presentingController.presentViewController(picker, animated = true, completion = null)
                        }
                    },
                ) {
                    Text(stringResource(Res.string.choose_from_gallery))
                }
            }
        }
    }
}

private fun resolveDurationMs(url: NSURL?): Long {
    if (url == null) return 0L
    val asset = AVURLAsset.URLAssetWithURL(url, options = null)
    return (asset.duration.useContents { value.toDouble() / timescale.toDouble() } * 1000.0).toLong()
}

private fun topViewController(): platform.UIKit.UIViewController? {
    var controller = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return null
    while (controller.presentedViewController != null) {
        controller = controller.presentedViewController!!
    }
    return controller
}

private class VideoPickerDelegate(
    private val onAssetSelected: (String) -> Unit,
    private val onDismiss: () -> Unit,
) : NSObject(),
    PHPickerViewControllerDelegateProtocol {
    override fun picker(
        picker: PHPickerViewController,
        didFinishPicking: List<*>,
    ) {
        val result = didFinishPicking.firstOrNull() as? PHPickerResult
        val assetIdentifier = result?.assetIdentifier

        picker.dismissViewControllerAnimated(true, completion = null)

        if (assetIdentifier.isNullOrBlank()) {
            onDismiss()
            return
        }

        onAssetSelected(assetIdentifier)
    }
}
