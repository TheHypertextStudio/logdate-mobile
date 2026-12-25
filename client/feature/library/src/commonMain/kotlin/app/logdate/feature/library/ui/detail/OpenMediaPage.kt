@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui.detail

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.logdate.client.stickerkit.StickerImage
import app.logdate.feature.editor.ui.common.MediaFrame
import app.logdate.feature.editor.ui.common.MediaFrameDefaults
import app.logdate.feature.editor.ui.common.mediaCaptionShade
import app.logdate.feature.editor.ui.video.CaptionedPlayer
import app.logdate.feature.editor.ui.video.VideoPlayerContent
import app.logdate.feature.library.ui.arrange.HANDWRITTEN_PAGE_SHAPE
import app.logdate.feature.library.ui.arrange.HandwrittenPage
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.common.formatting.dateAndClockTime
import app.logdate.ui.media.spokenMediaWords
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaScrim
import app.logdate.util.formatDateLocalized
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.cd_library_photo_full
import logdate.client.feature.library.generated.resources.cd_library_video_badge
import logdate.client.feature.library.generated.resources.cd_zoom_in
import logdate.client.feature.library.generated.resources.cd_zoom_out
import logdate.client.feature.library.generated.resources.library_audio_recording
import logdate.client.feature.library.generated.resources.library_metadata_type_handwriting
import logdate.client.feature.library.generated.resources.library_metadata_type_sticker
import logdate.client.feature.library.generated.resources.library_open_day
import logdate.client.feature.library.generated.resources.library_open_sticker_photo
import logdate.client.feature.library.generated.resources.library_open_sticker_video
import logdate.client.feature.library.generated.resources.library_place_and_date
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.time.Instant

/**
 * One photo, video, handwritten page or sticker, whole and as large as its page allows, with its words over its bottom edge.
 *
 * @param place where it was taken, or null while that is not known.
 * @param onOpenStickerSource opens what a sticker was cut from. Null for anything else.
 * @param wordsVisible turn off to show the picture alone.
 */
@Composable
internal fun OpenMediaPage(
    item: MediaViewerItem,
    place: String?,
    wordsVisible: Boolean,
    onOpenDay: ((LocalDate) -> Unit)?,
    onTap: () -> Unit,
    onZoomChange: (Boolean) -> Unit,
    onSwipeUp: () -> Unit,
    onSwipeDown: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenStickerSource: OpenStickerSource? = null,
) {
    var zoomed by remember(item.uid) { mutableStateOf(false) }
    Box(modifier.swipesUpAndDown(enabled = !zoomed, onSwipeUp, onSwipeDown), contentAlignment = Alignment.Center) {
        val words: @Composable (
            Color,
        ) -> Unit = { ink -> MediaWords(item.caption, place, item.capturedAt, ink, onOpenDay, onOpenStickerSource) }
        ContentSwap(targetState = item.isVideo, contentAlignment = Alignment.Center) { isVideo ->
            if (isVideo) {
                LaunchedEffect(item.uid) { onZoomChange(false) }
                // The player has buttons of its own along its top edge, so it starts below the page's.
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(top = TopControlsHeight)
                        .pointerInput(item.uid) { detectTapGestures { onTap() } },
                    contentAlignment = Alignment.Center,
                ) {
                    CaptionedPlayer(
                        player = { VideoPlayerContent(uri = item.uri) },
                        caption = {
                            Presence(visible = wordsVisible, axis = PresenceAxis.Fade) {
                                Box(Modifier.mediaCaptionShade()) { words(MaterialTheme.colorScheme.onMediaScrim) }
                            }
                        },
                    )
                }
            } else {
                ZoomablePicture(
                    item = item,
                    wordsVisible = wordsVisible,
                    words = words,
                    onTap = onTap,
                    onZoomChange = {
                        zoomed = it
                        onZoomChange(it)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * What the person wrote about it, then where and when it was taken or made. The date opens that day in
 * Timeline. A sticker also has a way to the photo it was cut from.
 */
@Composable
private fun MediaWords(
    caption: String,
    place: String?,
    capturedAt: Instant?,
    ink: Color,
    onOpenDay: ((LocalDate) -> Unit)?,
    onOpenStickerSource: OpenStickerSource?,
) {
    Column(Modifier.verticalScroll(rememberScrollState()).testTag(OpenMediaTags.WORDS)) {
        Presence(value = caption.ifBlank { null }) { words -> Text(words, color = ink, style = MaterialTheme.typography.bodyLarge) }
        Presence(value = capturedAt?.toLocalDateTime(TimeZone.currentSystemDefault())?.date) { day ->
            val date = formatDateLocalized(day)
            DayLink(
                text = if (place == null) date else stringResource(Res.string.library_place_and_date, place, date),
                ink = ink,
                onClick = onOpenDay?.let { open -> { open(day) } },
                clickLabel = stringResource(Res.string.library_open_day),
            )
        }
        Presence(value = onOpenStickerSource) { source ->
            val label =
                stringResource(if (source.isVideo) Res.string.library_open_sticker_video else Res.string.library_open_sticker_photo)
            DayLink(text = label, ink = ink, onClick = source.open, clickLabel = label)
        }
    }
}

@Composable
private fun ZoomablePicture(
    item: MediaViewerItem,
    wordsVisible: Boolean,
    words: @Composable (Color) -> Unit,
    onTap: () -> Unit,
    onZoomChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember(item.uid) { mutableFloatStateOf(1f) }
    var offset by remember(item.uid) { mutableStateOf(Offset.Zero) }
    var pageSize by remember { mutableStateOf(IntSize.Zero) }
    var readShape by remember(item.uid) { mutableStateOf<Float?>(null) }
    val latestOnTap by rememberUpdatedState(onTap)
    val transformableState =
        rememberTransformableState { _, zoomChange, panChange, _ ->
            scale = (scale * zoomChange).coerceIn(1f, MAX_ZOOM)
            offset = clampPhotoOffset(offset + panChange, pageSize, scale)
            onZoomChange(scale > 1f)
        }

    fun toggleZoom(at: Offset) {
        scale = if (scale > 1f) 1f else TAP_ZOOM
        val center = Offset(pageSize.width / 2f, pageSize.height / 2f)
        offset = clampPhotoOffset((center - at) * (scale - 1f), pageSize, scale)
        onZoomChange(scale > 1f)
    }
    LaunchedEffect(item.uid) { onZoomChange(false) }

    Box(
        modifier
            .onSizeChanged { pageSize = it }
            .transformable(transformableState, canPan = { scale > 1f })
            .pointerInput(item.uid) { detectTapGestures(onTap = { latestOnTap() }, onDoubleTap = ::toggleZoom) },
        contentAlignment = Alignment.Center,
    ) {
        val shape =
            when {
                // A sticker has no edges of its own to put words on, so they go at the bottom of the page.
                item.sticker != null -> pageSize.takeIf { it.height > 0 }?.let { it.width.toFloat() / it.height } ?: 1f

                item.isHandwriting -> HANDWRITTEN_PAGE_SHAPE

                else -> item.shape ?: readShape ?: MediaFrameDefaults.LOADING_RATIO
            }
        // Larger text needs more room, but never so much that the sticker has little left.
        val stickerWordsRoom =
            with(LocalDensity.current) { maxOf(StickerWordsRoom, minOf(StickerWordsRoom * fontScale, pageSize.height.toDp() / 3)) }
        // The words stop short of the zoom button only where the photo reaches under it.
        val zoomButtonCoversWords =
            with(LocalDensity.current) {
                val photoWidth = minOf(pageSize.width.toFloat(), pageSize.height * shape)
                val beside = (pageSize.width - photoWidth) / 2
                val below = (pageSize.height - photoWidth / shape) / 2
                beside < ZoomButtonRoom.toPx() && below < ZoomButtonRoom.toPx()
            }
        MediaFrame(
            presentation = PhotoPresentation.EdgeToEdge,
            aspectRatio = shape,
            caption = { ink -> Box(Modifier.padding(end = if (zoomButtonCoversWords) ZoomButtonRoom else 0.dp)) { words(ink) } },
            captionVisible = wordsVisible,
            captionMax = if (item.sticker == null) WordsMaxHeight else maxOf(WordsMaxHeight, stickerWordsRoom),
            // Nothing is cut off an open photo, its corners included.
            shape = RectangleShape,
            modifier =
                Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        ) {
            ContentSwap(targetState = item, contentKey = { it.isHandwriting to (it.sticker != null) }) { shown ->
                if (shown.sticker != null) {
                    StickerImage(
                        artwork = shown.sticker.artwork,
                        style = shown.sticker.style,
                        contentDescription = item.description(),
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = Spacing.xl)
                                .padding(top = TopControlsHeight, bottom = stickerWordsRoom),
                    )
                } else if (shown.isHandwriting) {
                    HandwrittenPage(item.uid, Modifier.fillMaxSize())
                } else {
                    AsyncImage(
                        model = item.uri,
                        contentDescription = item.description(),
                        // A saved shape that turns out wrong shows bars, never a cut-off photo.
                        contentScale = ContentScale.Fit,
                        onSuccess = { loaded ->
                            readShape =
                                loaded.painter.intrinsicSize
                                    .let { it.width / it.height }
                                    .takeIf(Float::isFinite)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        // Pinching and double tapping are hard or impossible for some people.
        Presence(
            visible = wordsVisible || scale > 1f,
            modifier = Modifier.align(Alignment.BottomEnd),
            axis = PresenceAxis.Fade,
        ) {
            val zoomLabel = stringResource(if (scale > 1f) Res.string.cd_zoom_out else Res.string.cd_zoom_in)
            IconTooltip(label = zoomLabel) {
                IconButton(
                    onClick = { toggleZoom(Offset(pageSize.width / 2f, pageSize.height / 2f)) },
                    modifier = Modifier.padding(Spacing.sm),
                    colors =
                        IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.mediaScrim,
                            contentColor = MaterialTheme.colorScheme.onMediaScrim,
                        ),
                ) { Icon(if (scale > 1f) Icons.Filled.ZoomOut else Icons.Filled.ZoomIn, zoomLabel) }
            }
        }
    }
}

/** What a screen reader says for this item: its kind, the person's words for it, and when it was taken. */
@Composable
internal fun MediaViewerItem.description(): String =
    listOfNotNull(
        stringResource(
            when {
                sticker != null -> Res.string.library_metadata_type_sticker
                isHandwriting -> Res.string.library_metadata_type_handwriting
                isAudio -> Res.string.library_audio_recording
                isVideo -> Res.string.cd_library_video_badge
                else -> Res.string.cd_library_photo_full
            },
        ),
        spokenMediaWords(altText, caption).ifEmpty { null },
        capturedAt?.dateAndClockTime(),
    ).joinToString(", ")

/** Follows the finger with the picture, and acts once it has moved far enough. */
@Composable
private fun Modifier.swipesUpAndDown(
    enabled: Boolean,
    onSwipeUp: () -> Unit,
    onSwipeDown: () -> Unit,
): Modifier {
    val up by rememberUpdatedState(onSwipeUp)
    val down by rememberUpdatedState(onSwipeDown)
    val scope = rememberCoroutineScope()
    val dragged = remember { Animatable(0f) }
    return graphicsLayer { translationY = dragged.value.coerceAtLeast(0f) }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            detectVerticalDragGestures(
                onDragCancel = { scope.launch { dragged.animateTo(0f) } },
                onDragEnd = {
                    val distance = dragged.value
                    scope.launch { dragged.animateTo(0f) }
                    if (abs(distance) > size.height * SWIPE_SHARE) {
                        if (distance < 0f) {
                            up()
                        } else {
                            down()
                        }
                    }
                },
            ) { change, amount ->
                change.consume()
                scope.launch { dragged.snapTo(dragged.value + amount) }
            }
        }
}

/** Keeps a zoomed photo covering its page, so it can't be dragged out of sight. */
internal fun clampPhotoOffset(
    offset: Offset,
    pageSize: IntSize,
    scale: Float,
): Offset {
    val maxX = pageSize.width * (scale - 1f).coerceAtLeast(0f) / 2f
    val maxY = pageSize.height * (scale - 1f).coerceAtLeast(0f) / 2f
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

/** The height of the page's own buttons, for anything that starts below them. */
internal val TopControlsHeight = 64.dp

/** Room for a few lines of the person's words above the date. More of them scroll. */
private val WordsMaxHeight = 200.dp

/** The least room under a sticker for its date and the way to its photo. */
private val StickerWordsRoom = 128.dp
private val ZoomButtonRoom = 64.dp
private const val MAX_ZOOM = 4f
private const val TAP_ZOOM = 2.5f
private const val SWIPE_SHARE = 0.12f
