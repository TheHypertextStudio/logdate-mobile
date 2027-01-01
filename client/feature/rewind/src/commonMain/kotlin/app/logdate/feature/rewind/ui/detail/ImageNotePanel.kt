@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.detail

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.ui.common.parseMarkdownDocument
import app.logdate.ui.media.spokenMediaWords
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.rememberSystemReduceMotion
import coil3.compose.AsyncImage
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.cd_rewind_journal_photo
import logdate.client.feature.rewind.generated.resources.cd_rewind_video_frame
import logdate.client.feature.rewind.generated.resources.rewind_video_frame_label
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private val InstantPrintPaper = Color(0xFFF9F1E5)
private val InstantPrintInk = Color(0xFF2B1A24)
private val InstantPrintMetaInk = Color(0xFF6B505E)
private const val PRINT_ASPECT_RATIO = 1.5f

private fun Size.aspectRatioOrNull(): Float? = if (isSpecified && width > 0f && height > 0f) width / height else null

/**
 * Panel for displaying an image note within a rewind story.
 *
 * Captioned photos render as instant-print frames on `#F9F1E5` paper with `3.dp` outer corners,
 * a square-cut (`0.dp`) inner photo, and a generous bottom chin carrying the `18.sp` caption.
 * Uncaptioned photos render unframed and bare inside `24.dp` outer corners, in the picture's own shape.
 *
 * @param altText What the picture shows, read aloud before the caption and never drawn
 */
@Composable
fun ImageNotePanel(
    imageUri: String,
    caption: String?,
    dateFormatted: String,
    altText: String = "",
    isVideoFrame: Boolean = false,
    modifier: Modifier = Modifier,
    memoryId: String = "image-memory",
) {
    var loadState by remember(imageUri) { mutableStateOf<RewindMemoryLoadState>(RewindMemoryLoadState.Loading) }
    val previewPainter = if (LocalInspectionMode.current) LocalRewindPreviewPainters.current[imageUri] else null
    val displayedLoadState = if (previewPainter != null) RewindMemoryLoadState.Ready else loadState
    val hasCaption = !caption.isNullOrBlank()
    // Stored Rewind media has no dimensions. A print keeps its 3:2 window and fits the picture on its paper. Without a
    // caption the frame takes the picture's own shape as soon as it has loaded.
    var loadedAspectRatio by remember(imageUri) { mutableStateOf<Float?>(null) }
    val pictureAspectRatio = (previewPainter?.intrinsicSize?.aspectRatioOrNull() ?: loadedAspectRatio).takeIf { !hasCaption }
    val reduceMotion by rememberSystemReduceMotion()
    val preferredAspectRatio by animateFloatAsState(
        targetValue = pictureAspectRatio ?: PRINT_ASPECT_RATIO,
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "RewindPictureShape",
    )
    val contentScale = if (hasCaption) ContentScale.Fit else ContentScale.Crop
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val captionStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 24.sp)
    val metaStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, lineHeight = 18.sp)
    val plainCaption = remember(caption) { caption?.let { parseMarkdownDocument(it).plainText }.orEmpty() }
    val markdownBlockAllowancePx =
        with(density) {
            val lines = caption.orEmpty().lines()
            val headingCount = lines.count { it.trimStart().startsWith("#") }
            val paragraphBreakCount = lines.count { it.isBlank() }
            (headingCount * 14.dp.toPx()) + (paragraphBreakCount * 8.dp.toPx())
        }
    val metaReservePx =
        with(density) {
            if (hasCaption && (dateFormatted.isNotBlank() || isVideoFrame)) {
                textMeasurer.measure(dateFormatted.ifBlank { " " }, metaStyle, maxLines = 1).size.height + 12.dp.toPx()
            } else {
                0f
            }
        }
    RewindMemoryStage(modifier) { availableHeight ->
        BoxWithConstraints {
            val layout =
                with(density) {
                    resolveRewindMediaLayout(
                        availableWidth = minOf(maxWidth, RewindMediaMaxWidth).toPx(),
                        availableHeight = availableHeight.toPx(),
                        preferredMediaAspectRatio = preferredAspectRatio,
                        headerHeight = 0f,
                        minFrameInset = 12.dp.toPx(),
                        maxFrameInset = 24.dp.toPx(),
                        minimumReadableWidth = RewindMinimumReadableWidth.toPx(),
                        hasCaption = hasCaption,
                    ) { mediaWidth ->
                        textMeasurer
                            .measure(
                                plainCaption,
                                captionStyle,
                                constraints = Constraints(maxWidth = mediaWidth.roundToInt().coerceAtLeast(1)),
                            ).size.height +
                            markdownBlockAllowancePx +
                            metaReservePx
                    }
                }
            val frameInsetDp = with(density) { layout.frameInset.toDp() }
            RewindMemoryFrame(
                memoryId = memoryId,
                loadState = displayedLoadState,
                modifier = with(density) { Modifier.size(layout.width.toDp(), layout.height.toDp()) },
                backgroundColor = if (hasCaption) InstantPrintPaper else Color(0xFF1A1A1A),
                shape = RoundedCornerShape(if (hasCaption) 3.dp else 24.dp),
            ) {
                Box(Modifier.fillMaxWidth().testTag("rewind-media-content")) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = frameInsetDp, end = frameInsetDp, top = frameInsetDp),
                    ) {
                        val pictureFrom =
                            stringResource(
                                if (isVideoFrame) Res.string.cd_rewind_video_frame else Res.string.cd_rewind_journal_photo,
                                dateFormatted,
                            )
                        val description =
                            listOf(pictureFrom, spokenMediaWords(altText, caption.orEmpty()))
                                .filter { it.isNotEmpty() }
                                .joinToString(", ")
                        val imageModifier =
                            with(density) {
                                Modifier
                                    .fillMaxWidth()
                                    .height(layout.mediaHeight.toDp())
                                    .testTag("rewind_media_$memoryId")
                            }
                        @StaticBranch(StaticBranchReason.Inspection)
                        if (previewPainter != null) {
                            Image(
                                painter = previewPainter,
                                contentDescription = description,
                                modifier = imageModifier,
                                contentScale = contentScale,
                            )
                        } else {
                            AsyncImage(
                                model = imageUri,
                                contentDescription = description,
                                modifier = imageModifier,
                                contentScale = contentScale,
                                onLoading = { loadState = RewindMemoryLoadState.Loading },
                                onError = { loadState = RewindMemoryLoadState.Unavailable },
                                onSuccess = {
                                    loadedAspectRatio = it.painter.intrinsicSize.aspectRatioOrNull()
                                    loadState = RewindMemoryLoadState.Ready
                                },
                            )
                        }
                        Presence(value = caption?.takeIf { it.isNotBlank() }) { shownCaption ->
                            val chinHeightDp = with(density) { layout.captionHeight.toDp() }
                            val showMeta = dateFormatted.isNotBlank() || isVideoFrame
                            Column(
                                verticalArrangement = Arrangement.SpaceBetween,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(chinHeightDp)
                                        .padding(vertical = minOf(12.dp, chinHeightDp / 6)),
                            ) {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .weight(1f, fill = false)
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    RewindRichMemoryText(
                                        content = shownCaption,
                                        textStyle = captionStyle,
                                        textColor = InstantPrintInk,
                                        useDarkColorScheme = false,
                                    )
                                }
                                Presence(visible = showMeta) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                        horizontalArrangement = PresenceArrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = dateFormatted,
                                            modifier = Modifier.weight(1f),
                                            style = metaStyle,
                                            color = InstantPrintMetaInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Presence(visible = isVideoFrame, axis = PresenceAxis.Horizontal) {
                                            Text(
                                                text = stringResource(Res.string.rewind_video_frame_label),
                                                style = metaStyle,
                                                color = InstantPrintMetaInk,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Presence(
                        visible = !hasCaption && isVideoFrame,
                        modifier = Modifier.align(Alignment.TopEnd).padding(14.dp),
                        axis = PresenceAxis.None,
                    ) {
                        Text(
                            text = stringResource(Res.string.rewind_video_frame_label),
                            style = metaStyle,
                            color = Color.White,
                            maxLines = 1,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.Black.copy(alpha = 0.56f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
