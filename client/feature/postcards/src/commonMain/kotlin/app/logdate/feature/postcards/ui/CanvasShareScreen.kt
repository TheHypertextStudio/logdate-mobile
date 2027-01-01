@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.plainTextClipEntry
import app.logdate.ui.theme.Spacing
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.launch
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_image_count
import logdate.client.feature.postcards.generated.resources.postcards_slide_number
import logdate.client.feature.postcards.generated.resources.postcards_slides_together
import logdate.client.ui.generated.resources.common_back
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Shows the images a canvas becomes, and shares or saves them.
 *
 * The images lie apart, as the files they are. Pinching them, or the button for it, brings them together edge to edge
 * the way a carousel shows them.
 *
 * @param slide the slide in view, which [onSlide] changes
 * @param slides where the slides were on the screen before this one
 * @param onCaption keeps the words that go with the images
 * @param onPrint prints and mails a postcard, from the image it was made into. Null while that isn't offered.
 */
@Composable
internal fun CanvasShareScreen(
    document: PostcardDocument,
    stickerUris: Map<Uuid, String>,
    painter: CanvasPainter,
    images: CanvasImages,
    slide: Int,
    onSlide: (Int) -> Unit,
    slides: SlidesPosition,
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
        images = images,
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
        slide = slide,
        onSlide = onSlide,
        viewport = rememberCanvasViewportState(slides),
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
    slide: Int = 0,
    onSlide: (Int) -> Unit = {},
    viewport: CanvasViewportState = rememberCanvasViewportState(),
) {
    val caption = rememberCaption(document, onCaption)
    // A carousel is several pictures, and a card has one front.
    val print = onPrint?.takeIf { document.frame.imageCount == 1 }?.let { open -> { state.imageUris?.firstOrNull()?.let(open) ?: Unit } }
    PlatformBackHandler(enabled = true, onBack = onBack)
    val scene = remember(document, painter) { CanvasScene.of(document, painter) }
    val areas = scene.slides
    val squeeze = rememberSlideSqueeze()
    val density = LocalDensity.current

    val slides: @Composable () -> Unit = {
        SlidesSurface(
            document = document,
            scene = scene,
            slide = slide,
            painter = painter,
            images = images,
            viewport = viewport,
            arrangement = { with(density) { finishedSlides(squeeze.spread) { it.toPx() } } },
            slideName = { stringResource(Res.string.postcards_slide_number, it + 1, areas.size) },
            onSlide = onSlide,
            squeeze = squeeze,
        )
    }

    @Composable
    fun ManySlides(content: @Composable () -> Unit) = Presence(visible = areas.size > 1, axis = PresenceAxis.None) { content() }

    val strip: @Composable () -> Unit = {
        ManySlides {
            SlideStrip(
                scene = scene,
                count = areas.size,
                slide = slide,
                painter = painter,
                images = images,
                onSlide = onSlide,
                onAddSlide = null,
            )
        }
    }
    val squeezeButton: @Composable () -> Unit = { ManySlides { SqueezeButton(squeeze) } }
    val count = imageCount(areas.size)
    val parts =
        ShareParts(
            count = count,
            isCarousel = areas.size > 1,
            grid = { modifier ->
                SlideGrid(scene, slide, painter, images, onSlide, modifier)
            },
            strip = strip,
            squeeze = squeezeButton,
            caption = { modifier, lines -> CaptionField(caption, modifier, lines) },
            actions = { isStacked ->
                ShareActions(
                    state = state,
                    count = areas.size,
                    isStacked = isStacked,
                    isCropped = areas.size > 1 && !document.frame.fitsInstagram(painter.contentArea(document)),
                    onShare = { onShare(caption.text.toString()) },
                    onSave = onSave,
                    onRetry = onRetry,
                    onPrint = print,
                )
            },
        )

    /** How tall the slides have to be to use all of a width. */
    fun slideHeight(width: Dp): Dp = scene.subject(slide).heightAcross(width.value, finishedSlides(squeeze.spread) { it.value }).dp

    @Composable
    fun Stage(
        controls: FloatingControls,
        insets: WindowInsets,
    ) = FloatingLayout(::slideHeight, slides, controls, viewport.covered, Modifier.fillMaxSize(), insets)

    FoldedHalves(
        canvas = { isWiderThanTall, insets ->
            val controls =
                if (isWiderThanTall) {
                    FloatingControls(
                        start = { FloatingBackButton(onBack) },
                        end = { ManySlides { SqueezeButton(squeeze, isOverSlides = true) } },
                    )
                } else {
                    FloatingControls(top = { ShareTopBar(document.title, count, onBack, squeezeButton) })
                }
            Stage(controls, insets)
        },
        controls = { HalfOfSharing(parts, it) },
    ) { insets ->
        val controls =
            when {
                maxWidth > maxHeight && maxHeight < TallHeight -> {
                    FloatingControls(
                        start = { FloatingBackButton(onBack) },
                        end = { ShortSharePanel(parts, Modifier.width(280.dp).fillMaxHeight()) },
                    )
                }

                maxWidth > maxHeight || maxWidth >= WideWidth -> {
                    FloatingControls(
                        top = { ShareTopBar(document.title, count, onBack, squeezeButton) },
                        end = { TallSharePanel(parts, sidePanel) },
                    )
                }

                else -> {
                    FloatingControls(
                        top = { ShareTopBar(document.title, count, onBack, squeezeButton) },
                        strip = strip,
                        bottom = { ShareCard(parts) },
                    )
                }
            }
        Stage(controls, insets)
    }
}

/** A panel beside the slides, as tall as the window like the editor's. */
private val sidePanel = Modifier.width(340.dp).fillMaxHeight()

/** Everything but the slides, in the half of a folded device that lies in the hand. */
@Composable
private fun HalfOfSharing(
    parts: ShareParts,
    insets: WindowInsets,
) = BoxWithConstraints(Modifier.fillMaxSize().fadesWithControls().windowInsetsPadding(insets)) {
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
    actions: @Composable () -> Unit,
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
        actions()
    }
}

/** Brings the slides together or apart, for everyone who doesn't pinch. */
@Composable
private fun SqueezeButton(
    squeeze: SlideSqueeze,
    isOverSlides: Boolean = false,
) {
    val palette = MaterialTheme.colorScheme
    val name = stringResource(Res.string.postcards_slides_together)
    IconTooltip(name) {
        IconToggleButton(
            checked = squeeze.isTogether,
            onCheckedChange = { squeeze.isTogether = it },
            shapes = IconButtonDefaults.toggleableShapes(),
            colors =
                IconButtonDefaults.iconToggleButtonColors(
                    containerColor = if (isOverSlides) palette.surfaceContainerHigh else Color.Transparent,
                    contentColor = palette.onSurface,
                    checkedContainerColor = palette.secondaryContainer,
                    checkedContentColor = palette.onSecondaryContainer,
                ),
        ) { Icon(Icons.Outlined.ViewCarousel, name) }
    }
}

/**
 * How the finished slides lie when they are [spread] apart, from 0 for edge to edge to 1.
 *
 * @param size turns a distance into the unit the slides are laid out in
 */
private fun finishedSlides(
    spread: Float,
    size: (Dp) -> Float,
) = SlideArrangement(
    margin = size(SlideMargin) * spread,
    gap = size(SlideGap) * spread,
    peek = size(NextSlideShows) * spread,
    surroundings = 0f,
)

private val SlideMargin = 16.dp
private val SlideGap = 20.dp

/** How much room there is for the gap beside a slide and the edge of the next one. */
private val NextSlideShows = 32.dp
