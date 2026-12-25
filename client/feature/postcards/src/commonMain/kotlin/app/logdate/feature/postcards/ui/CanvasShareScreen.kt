@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_fits_instagram
import logdate.client.feature.postcards.generated.resources.postcards_image_count
import logdate.client.feature.postcards.generated.resources.postcards_instagram_crops
import logdate.client.feature.postcards.generated.resources.postcards_make_failed
import logdate.client.feature.postcards.generated.resources.postcards_making_image
import logdate.client.feature.postcards.generated.resources.postcards_no_locations
import logdate.client.feature.postcards.generated.resources.postcards_print_and_mail
import logdate.client.feature.postcards.generated.resources.postcards_save_images
import logdate.client.feature.postcards.generated.resources.postcards_save_images_failed
import logdate.client.feature.postcards.generated.resources.postcards_saved_images
import logdate.client.feature.postcards.generated.resources.postcards_slide_number
import logdate.client.ui.generated.resources.common_back
import logdate.client.ui.generated.resources.common_retry
import logdate.client.ui.generated.resources.common_share
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.roundToInt
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Shows the images a canvas becomes, and shares or saves them.
 *
 * @param onPrint prints and mails a postcard, from the image it was made into. Null while that isn't offered.
 */
@Composable
internal fun CanvasShareScreen(
    document: PostcardDocument,
    stickerUris: Map<Uuid, String>,
    painter: CanvasPainter,
    onBack: () -> Unit,
    onPrint: ((String) -> Unit)? = null,
    viewModel: CanvasShareViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalPlatformContext.current
    LaunchedEffect(document) { viewModel.make(document, stickerUris, painter, context) }
    CanvasShareContent(
        document = document,
        state = state,
        painter = painter,
        images = rememberCanvasImages(document, stickerUris),
        onBack = onBack,
        onShare = { viewModel.share(document.title) },
        onSave = viewModel::save,
        onRetry = { viewModel.make(document, stickerUris, painter, context) },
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
    onShare: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onPrint: ((String) -> Unit)? = null,
) {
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
    val card: @Composable (Modifier, Boolean) -> Unit = { modifier, hasTitle ->
        ShareCard(modifier, title = imageCount(areas.size).takeIf { hasTitle }) {
            ShareNotes(document, painter)
            ShareActions(state, areas.size, onShare, onSave, onRetry, print)
        }
    }
    val top: @Composable () -> Unit = { ShareTopBar(document.title, imageCount(areas.size), onBack) }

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
            canvas = { Stage(FloatingControls(), it) },
            controls = {
                val controls = FloatingControls(top = top, strip = strip, bottom = { card(Modifier, false) })
                FloatingLayout(null, {}, controls, {}, Modifier.fillMaxSize(), it)
            },
        ) { insets ->
            val controls =
                when {
                    maxWidth > maxHeight && maxHeight < TallHeight -> {
                        FloatingControls(
                            start = { FloatingBackButton(onBack, Modifier.padding(vertical = Spacing.sm)) },
                            end = { SideCard { card(it, true) } },
                        )
                    }

                    maxWidth > maxHeight -> {
                        FloatingControls(top = top, end = { SideCard { card(it, false) } }, strip = strip)
                    }

                    else -> {
                        FloatingControls(top = top, strip = strip, bottom = { card(Modifier, false) })
                    }
                }
            Stage(controls, insets)
        }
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
            Presence(visible = title.isNotEmpty()) {
                Text(count, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Centers a card beside the slides. */
@Composable
private fun SideCard(card: @Composable (Modifier) -> Unit) {
    Box(Modifier.fillMaxHeight().padding(vertical = Spacing.lg), contentAlignment = Alignment.Center) { card(Modifier.width(SideWidth)) }
}

@Composable
private fun ShareCard(
    modifier: Modifier,
    title: String?,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier.widthIn(max = CardMaxWidth),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = PanelElevation,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(Spacing.lg),
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg),
        ) {
            Presence(value = title) { Text(it, style = MaterialTheme.typography.titleMedium, modifier = Modifier.headingText()) }
            content()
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

@Composable
private fun ShareNotes(
    document: PostcardDocument,
    painter: CanvasPainter,
    modifier: Modifier = Modifier,
) {
    val fits = document.frame.fitsInstagram(painter.contentArea(document))
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        ShareNote(
            if (fits) Icons.Outlined.CheckCircle else Icons.Outlined.Crop,
            stringResource(if (fits) Res.string.postcards_fits_instagram else Res.string.postcards_instagram_crops),
        )
        ShareNote(Icons.Outlined.LocationOff, stringResource(Res.string.postcards_no_locations))
    }
}

@Composable
private fun ShareActions(
    state: CanvasShareState,
    count: Int,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onPrint: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val isReady = state.imageUris != null
    Column(modifier.fillMaxWidth(), verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
        MakingProgress(state, count)
        Presence(value = state.problem) { problem ->
            Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(
                        if (problem == ShareProblem.NOT_MADE) {
                            Res.string.postcards_make_failed
                        } else {
                            Res.string.postcards_save_images_failed
                        },
                    ),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick =
                        if (problem == ShareProblem.NOT_MADE) {
                            onRetry
                        } else {
                            onSave
                        },
                ) { Text(stringResource(UiRes.string.common_retry)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilledTonalButton(
                onClick = onSave,
                enabled = isReady && !state.isSaving && !state.isSaved,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonPadding,
                modifier = Modifier.weight(1.3f).heightIn(min = ButtonHeight),
            ) {
                ButtonLabel(
                    if (state.isSaved) Icons.Outlined.Check else Icons.Outlined.SaveAlt,
                    stringResource(if (state.isSaved) Res.string.postcards_saved_images else Res.string.postcards_save_images),
                )
            }
            Button(
                onClick = onShare,
                enabled = isReady,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonPadding,
                modifier = Modifier.weight(1f).heightIn(min = ButtonHeight),
            ) { ButtonLabel(Icons.Outlined.Share, stringResource(UiRes.string.common_share)) }
        }
        Presence(value = onPrint) { print ->
            FilledTonalButton(
                onClick = print,
                enabled = isReady,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = ButtonHeight),
            ) { ButtonLabel(Icons.Outlined.MailOutline, stringResource(Res.string.postcards_print_and_mail)) }
        }
    }
}

@Composable
private fun ButtonLabel(
    icon: ImageVector,
    text: String,
) {
    Icon(icon, contentDescription = null, Modifier.padding(end = Spacing.sm).size(ButtonDefaults.IconSize))
    Text(text, textAlign = TextAlign.Center)
}

/** Which image is being made, once that takes long enough to notice. */
@Composable
private fun MakingProgress(
    state: CanvasShareState,
    count: Int,
) {
    val isMaking = state.imageUris == null && state.problem == null
    val isSlow by produceState(false, isMaking) {
        value = false
        if (isMaking) {
            delay(NOTICEABLE_WAIT)
            value = true
        }
    }
    Presence(visible = isSlow) {
        val made by animateFloatAsState(state.made.toFloat() / count, MaterialTheme.motionScheme.defaultEffectsSpec())
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                stringResource(Res.string.postcards_making_image, (state.made + 1).coerceAtMost(count), count),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            LinearWavyProgressIndicator(progress = { made }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ShareNote(
    icon: ImageVector,
    text: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val SlideMargin = 16.dp
private val SlideGap = 20.dp

/** How much of the next slide is in view. */
private val NextSlideShows = 24.dp
private val SideWidth = 340.dp
private val CardMaxWidth = 480.dp
private val ButtonHeight = 48.dp
private val ButtonPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
private const val NOTICEABLE_WAIT = 400L
