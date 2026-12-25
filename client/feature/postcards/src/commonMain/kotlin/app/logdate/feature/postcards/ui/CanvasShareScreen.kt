@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package app.logdate.feature.postcards.ui

import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.platform.plainTextClipEntry
import app.logdate.ui.theme.Spacing
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.launch
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_image_count
import logdate.client.feature.postcards.generated.resources.postcards_image_size
import logdate.client.feature.postcards.generated.resources.postcards_slide_number
import logdate.client.ui.generated.resources.common_back
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.roundToInt
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Shows the images a canvas becomes, and shares or saves them.
 *
 * @param onCaption keeps the words that go with the images
 * @param onPrint prints and mails a postcard, from the image it was made into. Null while that isn't offered.
 */
@Composable
internal fun CanvasShareScreen(
    document: PostcardDocument,
    stickerUris: Map<Uuid, String>,
    painter: CanvasPainter,
    onBack: () -> Unit,
    onCaption: (String) -> Unit,
    onPrint: ((String) -> Unit)? = null,
    viewModel: CanvasShareViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalPlatformContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    // Writing a caption saves the canvas and changes nothing on the images.
    val drawn = remember(document) { document.copy(caption = "", modifiedAt = document.createdAt) }
    LaunchedEffect(drawn) { viewModel.make(drawn, stickerUris, painter, context) }
    CanvasShareContent(
        document = document,
        state = state,
        painter = painter,
        images = rememberCanvasImages(document, stickerUris),
        onBack = onBack,
        onCaption = onCaption,
        onShare = { caption ->
            scope.launch {
                // Instagram drops words that are shared with pictures, so they are ready to paste as well.
                if (caption.isNotBlank()) clipboard.setClipEntry(plainTextClipEntry(caption))
                viewModel.share(document.title, caption)
            }
        },
        onSave = viewModel::save,
        onRetry = { viewModel.make(drawn, stickerUris, painter, context) },
        onPrint = onPrint,
    )
}

@Composable
internal fun CanvasShareContent(
    document: PostcardDocument,
    state: CanvasShareState,
    painter: CanvasPainter,
    images: CanvasImages,
    onBack: () -> Unit,
    onCaption: (String) -> Unit,
    onShare: (caption: String) -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onPrint: ((String) -> Unit)? = null,
) {
    val caption = rememberCaption(document, onCaption)
    // A carousel is several pictures, and a card has one front.
    val print = onPrint?.takeIf { document.frame.imageCount == 1 }?.let { open -> { state.imageUris?.firstOrNull()?.let(open) ?: Unit } }
    PlatformBackHandler(enabled = true, onBack = onBack)
    val areas = document.slideAreas(painter.contentArea(document))
    val row = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val current by remember(areas.size) { derivedStateOf { row.slideInView(areas.size) } }
    var padding by remember { mutableStateOf(CanvasPadding()) }

    val slides: @Composable () -> Unit = { FinishedSlides(document, areas, painter, images, row, padding) }
    val strip: @Composable () -> Unit = {
        Presence(visible = areas.size > 1) {
            SlideStrip(
                document = document,
                slide = current,
                painter = painter,
                images = images,
                onSlide = { scope.launch { row.animateScrollToItem(it) } },
                onAddSlide = null,
            )
        }
    }
    val count = imageCount(areas.size)
    val parts =
        ShareParts(
            isCarousel = areas.size > 1,
            grid = { modifier ->
                SlideGrid(document, areas, current, painter, images, { scope.launch { row.animateScrollToItem(it) } }, modifier)
            },
            strip = strip,
            caption = { modifier, lines -> CaptionField(caption, modifier, lines) },
            actions = {
                ShareActions(
                    state = state,
                    count = areas.size,
                    shareDetail = instagramFit(document, painter),
                    saveDetail =
                        exportPixels(
                            areas.first(),
                        ).let { stringResource(Res.string.postcards_image_size, count, it.width, it.height) },
                    onShare = { onShare(caption.text.toString()) },
                    onSave = onSave,
                    onRetry = onRetry,
                    onPrint = print,
                )
            },
        )

    /** How tall the slides have to be to use all of a width, leaving a little of the next one in view. */
    fun slideHeight(width: Dp): Dp {
        val next = if (areas.size > 1) NextSlideShows else 0.dp
        return (width - SlideMargin * 2 - next) / areas.first().let { it.width / it.height } + SlideMargin * 2
    }

    @Composable
    fun Stage(
        controls: FloatingControls,
        insets: WindowInsets,
    ) = FloatingLayout(::slideHeight, slides, controls, { padding = it }, Modifier.fillMaxSize(), insets)

    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        FoldedHalves(
            canvas = { insets ->
                val controls =
                    if (maxWidth > maxHeight) {
                        FloatingControls(start = { FloatingBackButton(onBack, Modifier.padding(vertical = Spacing.sm)) })
                    } else {
                        FloatingControls(top = { ShareTopBar(document.title, count, onBack) })
                    }
                Stage(controls, insets)
            },
            controls = { HalfOfSharing(parts, it) },
        ) { insets ->
            val controls =
                when {
                    maxWidth > maxHeight && maxHeight < TallHeight -> {
                        FloatingControls(
                            start = { FloatingBackButton(onBack, Modifier.padding(vertical = Spacing.sm)) },
                            end = { ShortSharePanel(parts, sidePanel) },
                        )
                    }

                    maxWidth > maxHeight || maxWidth >= WideWidth -> {
                        FloatingControls(
                            top = { ShareTopBar(document.title, count, onBack) },
                            end = { TallSharePanel(parts, sidePanel) },
                        )
                    }

                    else -> {
                        FloatingControls(
                            top = { ShareTopBar(document.title, count, onBack) },
                            strip = strip,
                            bottom = { ShareCard(parts) },
                        )
                    }
                }
            Stage(controls, insets)
        }
    }
}

/** A panel beside the slides, as tall as the window like the editor's. */
private val sidePanel = Modifier.width(340.dp).fillMaxHeight().padding(vertical = Spacing.sm)

/** Everything but the slides, in the half of a folded device that lies in the hand. */
@Composable
private fun HalfOfSharing(
    parts: ShareParts,
    insets: WindowInsets,
) = BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(insets)) {
    val isWide = maxWidth > maxHeight
    ContentSwap(isWide) { wide ->
        val fill = Modifier.fillMaxSize().padding(Spacing.lg)
        if (wide) WideSharePanel(parts, fill) else TallSharePanel(parts, fill)
    }
}

@Composable
private fun imageCount(count: Int): String = pluralStringResource(Res.plurals.postcards_image_count, count, count)

/** The way back, with the name of the canvas and how many images it makes. */
@Composable
private fun ShareTopBar(
    title: String,
    count: String,
    onBack: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(UiRes.string.common_back)) }
        Column(Modifier.weight(1f)) {
            Text(
                title.ifEmpty { count },
                modifier = Modifier.headingText(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Presence(visible = title.isNotEmpty() && count.isNotEmpty()) {
                Text(count, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * The images as they come out, each one apart from the next, running on under the controls to the window's edges.
 * All of them sit in the middle when they fit side by side.
 */
@Composable
private fun FinishedSlides(
    document: PostcardDocument,
    areas: List<CanvasArea>,
    painter: CanvasPainter,
    images: CanvasImages,
    row: LazyListState,
    padding: CanvasPadding,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val covered = with(LocalDensity.current) { listOf(padding.left, padding.top, padding.right, padding.bottom).map { it.toDp() } }
        val (left, top, right, bottom) = covered
        val freeWidth = maxWidth - left - right
        val freeHeight = maxHeight - top - bottom
        val ratio = areas.first().let { it.width / it.height }
        val next = if (areas.size > 1) NextSlideShows else 0.dp
        val width = minOf((freeHeight - SlideMargin * 2) * ratio, freeWidth - SlideMargin * 2 - next).coerceAtLeast(1.dp)
        val allSlides = width * areas.size + SlideGap * (areas.size - 1)
        val side = maxOf(SlideMargin, (freeWidth - allSlides) / 2)
        val shadow = slideShadow()
        LazyRow(
            Modifier.fillMaxSize(),
            state = row,
            contentPadding = PaddingValues.Absolute(left = left + side, right = right + side, top = top, bottom = bottom),
            horizontalArrangement = Arrangement.spacedBy(SlideGap),
            verticalAlignment = Alignment.CenterVertically,
            flingBehavior = rememberSnapFlingBehavior(row, SnapPosition.Start),
        ) {
            items(areas.size) { index ->
                val name = stringResource(Res.string.postcards_slide_number, index + 1, areas.size)
                Box(
                    Modifier
                        .width(width)
                        .aspectRatio(ratio)
                        .semantics { contentDescription = name }
                        .dropShadow(RectangleShape, shadow)
                        .drawBehind { with(painter) { drawDocument(document, areas[index], images) } },
                )
            }
        }
    }
}

/** The slide the row has reached: the first at its start and the last at its end, however many show at once. */
private fun LazyListState.slideInView(count: Int): Int {
    val slide = layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0
    val step = slide.size + layoutInfo.mainAxisItemSpacing
    val all = step * count - layoutInfo.mainAxisItemSpacing
    val view = layoutInfo.viewportSize.width - layoutInfo.beforeContentPadding - layoutInfo.afterContentPadding
    if (all <= view) return 0
    val scrolled = firstVisibleItemIndex * step + firstVisibleItemScrollOffset
    return (scrolled.toFloat() / (all - view) * (count - 1)).roundToInt().coerceIn(0, count - 1)
}

private val SlideMargin = 16.dp
private val SlideGap = 20.dp

/** How much of the next slide is in view. */
private val NextSlideShows = 24.dp
