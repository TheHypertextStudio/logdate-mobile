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
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.mediaPaper
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaPaper
import app.logdate.ui.theme.onMediaScrim

/**
 * The one way a photo is drawn, in the editor and when opened from the Library. Visual media has
 * exactly two modes:
 *
 * - [PhotoPresentation.Framed]: a print. Paper borders the picture and the caption sits on the paper
 *   under it.
 * - [PhotoPresentation.EdgeToEdge]: the picture fills the frame and the caption is laid over its
 *   bottom edge on a shade.
 *
 * The frame fits itself, caption included, inside the space it is given while keeping [aspectRatio].
 * [caption] receives the text color for its mode. [media] fills the picture area.
 *
 * @param captionVisible whether an edge-to-edge caption and its shade are drawn. Turn it off to show
 *   the picture alone. A framed caption sits on paper, so it always shows.
 * @param captionMax the most room an edge-to-edge caption takes. It never covers more than the lower
 *   half of the picture either; a longer [caption] scrolls itself.
 * @param shape the corners of an edge-to-edge picture.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun MediaFrame(
    presentation: PhotoPresentation,
    aspectRatio: Float,
    caption: @Composable (Color) -> Unit,
    modifier: Modifier = Modifier,
    captionSpace: Dp = MediaFrameDefaults.CaptionSpace,
    captionVisible: Boolean = true,
    captionMax: Dp = MediaFrameDefaults.CaptionMax,
    shape: Shape = MediaFrameDefaults.edgeToEdgeShape,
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
                        if (unbounded) maxWidth else minOf(maxWidth, (maxHeight - framedExtra).coerceAtLeast(0.dp) * ratio + border * 2)
                    Column(
                        Modifier
                            .width(width)
                            .testTag(MediaFrameDefaults.FRAMED_TAG)
                            .background(MaterialTheme.colorScheme.mediaPaper, RoundedCornerShape(MediaFrameDefaults.PaperCorner))
                            .padding(start = border, top = border, end = border),
                    ) {
                        Box(Modifier.fillMaxWidth().aspectRatio(ratio).testTag(MediaFrameDefaults.MEDIA_TAG), content = media)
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
                    val captionLimit = minOf(captionMax, width / ratio / 2)
                    Box(
                        Modifier
                            .width(width)
                            .aspectRatio(ratio)
                            .clip(shape)
                            .testTag(MediaFrameDefaults.EDGE_TO_EDGE_TAG),
                    ) {
                        Box(Modifier.matchParentSize().testTag(MediaFrameDefaults.MEDIA_TAG), content = media)
                        Presence(
                            visible = captionVisible,
                            modifier = Modifier.align(Alignment.BottomStart),
                            axis = PresenceAxis.Fade,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = captionLimit)
                                    .mediaCaptionShade()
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
}

/** The shade a caption sits on where it is laid over the bottom edge of a photo or video, and the room around it. */
@Composable
fun Modifier.mediaCaptionShade(): Modifier {
    val shade = MaterialTheme.colorScheme.mediaScrim
    // It reaches full strength by the first line, so words stay readable over a bright picture.
    return background(Brush.verticalGradient(0f to Color.Transparent, SHADE_RAMP to shade))
        .padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 12.dp)
}

private const val SHADE_RAMP = 0.4f

object MediaFrameDefaults {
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
