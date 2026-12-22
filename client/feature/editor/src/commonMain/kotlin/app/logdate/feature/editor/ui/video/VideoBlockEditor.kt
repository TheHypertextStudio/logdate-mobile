package app.logdate.feature.editor.ui.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.common.MediaFrameDefaults
import app.logdate.feature.editor.ui.common.MediaOverlayCaptionArea
import app.logdate.feature.editor.ui.common.OverlayCaptionField
import app.logdate.feature.editor.ui.editor.VideoBlockUiState
import app.logdate.feature.editor.ui.formatMediaDuration
import app.logdate.feature.editor.ui.image.MediaActionsMenu
import app.logdate.feature.editor.ui.image.describedAs
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.mediaPaper
import app.logdate.ui.theme.onMediaPaper
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.delete_video
import org.jetbrains.compose.resources.stringResource

/**
 * Editor component for video blocks.
 * Displays either the video with playback controls and caption editing,
 * or a video picker UI if no video is selected.
 *
 * @param block The video block state
 * @param onBlockUpdated Callback when the block is updated
 * @param onDeleteRequested Callback when the block should be deleted
 * @param modifier Modifier for layout customization
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun VideoBlockEditor(
    block: VideoBlockUiState,
    onBlockUpdated: (VideoBlockUiState) -> Unit,
    onDeleteRequested: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // An empty video block offers the picker; a chosen clip replaces it through the shared swap.
    ContentSwap(targetState = block, contentKey = { it.uri != null }) { video ->
        if (video.uri != null) {
            VideoDisplayContent(
                block = video,
                onBlockUpdated = onBlockUpdated,
                onDeleteRequested = onDeleteRequested,
                modifier = modifier,
            )
        } else {
            VideoPickerContent(
                onVideoSelected = { uri, durationMs ->
                    onBlockUpdated(video.copy(uri = uri, durationMs = durationMs))
                },
                modifier = modifier,
            )
        }
    }
}

/**
 * Displays a video with playback controls and caption editing, in one of the two looks every photo
 * and video has: framed, on paper with the caption below, or edge to edge with the caption over the
 * bottom of the clip, where the player keeps no controls.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun VideoDisplayContent(
    block: VideoBlockUiState,
    onBlockUpdated: (VideoBlockUiState) -> Unit,
    onDeleteRequested: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onCaptionChanged: (String) -> Unit = { onBlockUpdated(block.copy(caption = it)) }
    // The player sizes itself to the clip, so each mode hugs the clip instead of filling the screen.
    ContentSwap(
        targetState = block.presentation,
        modifier = modifier.fillMaxSize().padding(8.dp),
        contentAlignment = Alignment.Center,
    ) { presentation ->
        when (presentation) {
            PhotoPresentation.EdgeToEdge -> {
                Box(Modifier.clip(MediaFrameDefaults.edgeToEdgeShape)) {
                    VideoPlayerArea(block, onBlockUpdated, onDeleteRequested)
                    // The caption spans the clip without widening it.
                    Box(Modifier.matchParentSize()) {
                        MediaOverlayCaptionArea(
                            caption = block.caption,
                            onCaptionChanged = onCaptionChanged,
                            modifier = Modifier.align(Alignment.BottomStart),
                        )
                    }
                }
            }

            PhotoPresentation.Framed -> {
                FramedVideo(
                    player = { VideoPlayerArea(block, onBlockUpdated, onDeleteRequested) },
                    caption = {
                        OverlayCaptionField(
                            caption = block.caption,
                            onCaptionChanged = onCaptionChanged,
                            color = MaterialTheme.colorScheme.onMediaPaper,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        )
                    },
                    modifier =
                        Modifier
                            .background(MaterialTheme.colorScheme.mediaPaper, RoundedCornerShape(MediaFrameDefaults.PaperCorner))
                            .padding(
                                start = MediaFrameDefaults.PaperBorder,
                                top = MediaFrameDefaults.PaperBorder,
                                end = MediaFrameDefaults.PaperBorder,
                            ),
                )
            }
        }
    }
}

/**
 * A print of a clip: the player at its own size, with the caption on the paper beneath it, as wide as
 * the clip. The caption keeps [MediaFrameDefaults.CaptionSpace] of the height, so a tall clip never
 * pushes it off screen.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun FramedVideo(
    player: @Composable () -> Unit,
    caption: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(contents = listOf(player, caption), modifier = modifier) { (playerMeasurables, captionMeasurables), constraints ->
        val captionSpace = MediaFrameDefaults.CaptionSpace.roundToPx()
        val playerHeight =
            if (constraints.hasBoundedHeight) (constraints.maxHeight - captionSpace).coerceAtLeast(0) else Constraints.Infinity
        val clip = playerMeasurables.single().measure(Constraints(maxWidth = constraints.maxWidth, maxHeight = playerHeight))
        val text =
            captionMeasurables.single().measure(
                Constraints(minWidth = clip.width, maxWidth = clip.width, minHeight = captionSpace, maxHeight = captionSpace),
            )
        layout(clip.width, clip.height + text.height) {
            clip.placeRelative(0, 0)
            text.placeRelative(0, clip.height)
        }
    }
}

/** The player with its actions on the top corner and its length on the bottom corner. */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun VideoPlayerArea(
    block: VideoBlockUiState,
    onBlockUpdated: (VideoBlockUiState) -> Unit,
    onDeleteRequested: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        CompositionLocalProvider(LocalVideoPlayerTrailingActionInset provides ActionsMenuWidth) {
            VideoPlayerContent(uri = block.uri ?: "", modifier = Modifier.describedAs(block.altText))
        }

        MediaActionsMenu(
            presentation = block.presentation,
            onPresentationChange = { onBlockUpdated(block.copy(presentation = it)) },
            isVideo = true,
            altText = block.altText,
            onAltTextChange = { onBlockUpdated(block.copy(altText = it)) },
            deleteLabel = stringResource(Res.string.delete_video),
            onDeleteRequested = onDeleteRequested,
            modifier = Modifier.align(Alignment.TopEnd),
        )

        Presence(
            value = block.durationMs.takeIf { it > 0 },
            modifier = Modifier.align(Alignment.BottomEnd),
            axis = PresenceAxis.None,
        ) { duration ->
            Surface(
                modifier = Modifier.padding(8.dp),
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.7f),
            ) {
                Text(
                    text = formatDuration(duration),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                )
            }
        }
    }
}

/** The room [MediaActionsMenu] takes at the player's top end: its touch area and the padding around it. */
private val ActionsMenuWidth = 56.dp

/**
 * Formats a duration in milliseconds to a MM:SS string.
 */
private fun formatDuration(durationMs: Long): String = formatMediaDuration(durationMs, false)

/**
 * Width that the host keeps at the player's top end for its own actions, such as an entry block's
 * menu. A player that puts controls at its top end places them beside this space, so the host's
 * actions never cover them.
 */
internal val LocalVideoPlayerTrailingActionInset = compositionLocalOf<Dp> { 0.dp }

/**
 * Platform-specific video player content.
 *
 * @param uri The URI of the video to play
 * @param modifier Modifier for layout customization
 */
@Suppress("ktlint:standard:function-naming")
@Composable
expect fun VideoPlayerContent(
    uri: String,
    modifier: Modifier = Modifier,
)

/**
 * Platform-specific video picker content.
 *
 * @param onVideoSelected Callback when a video is selected, providing URI and duration
 * @param modifier Modifier for layout customization
 */
@Suppress("ktlint:standard:function-naming")
@Composable
expect fun VideoPickerContent(
    onVideoSelected: (uri: String, durationMs: Long) -> Unit,
    modifier: Modifier = Modifier,
)
