package app.logdate.feature.editor.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.theme.mediaPaper
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaPaper
import app.logdate.ui.theme.onMediaScrim

/**
 * The one way a photo or video is drawn in the editor. Visual media has exactly two modes:
 *
 * - [PhotoPresentation.Framed]: a print. Paper borders the picture and the caption sits on the paper
 *   under it.
 * - [PhotoPresentation.EdgeToEdge]: the picture fills the frame and the caption is laid over its
 *   bottom edge on a shade.
 *
 * The frame fits itself, caption included, inside the space it is given while keeping [aspectRatio].
 * [caption] receives the text color for its mode. [media] fills the picture area.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun MediaFrame(
    presentation: PhotoPresentation,
    aspectRatio: Float,
    caption: @Composable (Color) -> Unit,
    modifier: Modifier = Modifier,
    captionSpace: Dp = MediaFrameDefaults.CaptionSpace,
    media: @Composable BoxScope.() -> Unit,
) {
    val ratio = aspectRatio.takeIf { it.isFinite() && it > 0f } ?: MediaFrameDefaults.LOADING_RATIO
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val border = MediaFrameDefaults.PaperBorder
        val framedExtra = border + captionSpace
        // A frame measured without a height limit (inside a scrolling list) simply takes the width.
        val unbounded = maxHeight == Dp.Infinity
        ContentSwap(targetState = presentation) { mode ->
            when (mode) {
                PhotoPresentation.Framed -> {
                    val width =
                        if (unbounded) {
                            maxWidth
                        } else {
                            minOf(
                                maxWidth,
                                (maxHeight - framedExtra).coerceAtLeast(0.dp) * ratio + border * 2,
                            )
                        }
                    Column(
                        Modifier
                            .width(width)
                            .testTag(MediaFrameDefaults.FRAMED_TAG)
                            .background(
                                MaterialTheme.colorScheme.mediaPaper,
                                RoundedCornerShape(MediaFrameDefaults.PaperCorner),
                            ).padding(start = border, top = border, end = border),
                    ) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(ratio).testTag(MediaFrameDefaults.MEDIA_TAG),
                            content = media,
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                // In a bounded space the caption keeps exactly the room the fit reserved and scrolls past it.
                                .heightIn(
                                    min = captionSpace,
                                    max = if (unbounded) maxOf(captionSpace, MediaFrameDefaults.CaptionMax) else captionSpace,
                                ).padding(vertical = 8.dp)
                                .testTag(MediaFrameDefaults.CAPTION_TAG),
                        ) {
                            caption(MaterialTheme.colorScheme.onMediaPaper)
                        }
                    }
                }

                PhotoPresentation.EdgeToEdge -> {
                    val width = if (unbounded) maxWidth else minOf(maxWidth, maxHeight * ratio)
                    // The caption never covers more than the lower half of the picture; past that it scrolls.
                    val captionMax = minOf(MediaFrameDefaults.CaptionMax, width / ratio / 2)
                    Box(
                        Modifier
                            .width(width)
                            .aspectRatio(ratio)
                            .clip(MediaFrameDefaults.edgeToEdgeShape)
                            .testTag(MediaFrameDefaults.EDGE_TO_EDGE_TAG),
                    ) {
                        Box(Modifier.matchParentSize().testTag(MediaFrameDefaults.MEDIA_TAG), content = media)
                        Box(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .heightIn(max = captionMax)
                                .background(
                                    Brush
                                        .verticalGradient(
                                            listOf(Color.Transparent, MaterialTheme.colorScheme.mediaScrim),
                                        ),
                                ).padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag(MediaFrameDefaults.CAPTION_TAG),
                        ) {
                            caption(MaterialTheme.colorScheme.onMediaScrim)
                        }
                    }
                }
            }
        }
    }
}

internal object MediaFrameDefaults {
    /** Room under a framed picture for an editable line or two of caption. */
    val CaptionSpace = 96.dp

    /** The most a caption takes before it scrolls, so it never buries the picture. */
    val CaptionMax = 120.dp
    val PaperBorder = 12.dp
    val PaperCorner = 4.dp

    /** Edge-to-edge media is clipped to the theme's large shape, like any other large surface. */
    val edgeToEdgeShape: Shape
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.shapes.large
    const val LOADING_RATIO = 4f / 3f
    const val FRAMED_TAG = "media_frame_framed"
    const val EDGE_TO_EDGE_TAG = "media_frame_edge_to_edge"
    const val MEDIA_TAG = "media_frame_media"
    const val CAPTION_TAG = "media_frame_caption"
}
