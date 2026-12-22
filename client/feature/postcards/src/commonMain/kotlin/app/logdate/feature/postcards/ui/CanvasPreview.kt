package app.logdate.feature.postcards.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.adaptive.HingeAwareOverlay
import app.logdate.ui.common.touchShortcut
import app.logdate.ui.media.ImmersivePreview
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberLogDateHaptics
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaScrim
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_slide_number
import org.jetbrains.compose.resources.stringResource
import kotlin.math.absoluteValue

/**
 * [document] as people will see it: one slide at a time on a dark ground, drawn just like the saved images.
 *
 * Swiping moves between slides without a gap, so a photo across two slides stays whole. Where the window has
 * room beside a slide, the ones next to it show dimmed, and tapping one goes to it. On a folded device
 * everything stays in one half.
 *
 * @param slide the slide to open on
 * @param onSlide called with the slide in view each time it changes
 */
@Composable
internal fun CanvasPreview(
    document: PostcardDocument,
    slide: Int,
    painter: CanvasPainter,
    images: CanvasImages,
    onSlide: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val areas = document.slideAreas(painter.contentArea(document))
    val pager = rememberPagerState(slide) { areas.size }
    val scope = rememberCoroutineScope()
    val haptics = rememberLogDateHaptics()
    val report by rememberUpdatedState(onSlide)
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.drop(1).collect { page ->
            haptics.detentTick()
            report(page)
        }
    }

    fun goTo(page: Int) {
        if (page in areas.indices) scope.launch { pager.animateScrollToPage(page) }
    }

    // Slides run left to right in every language, as they do in the saved images.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        ImmersivePreview(
            onClose = onClose,
            modifier = modifier,
            onKey = { event ->
                when (event.key) {
                    Key.DirectionLeft -> goTo(pager.targetPage - 1)
                    Key.DirectionRight -> goTo(pager.targetPage + 1)
                    else -> return@ImmersivePreview false
                }
                true
            },
            overlay = {
                HingeAwareOverlay {
                    Presence(
                        visible = areas.size > 1,
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                                .padding(Spacing.lg),
                        axis = PresenceAxis.None,
                    ) { SlideDots(pager) }
                }
            },
        ) {
            HingeAwareOverlay { PreviewSlides(document, areas, pager, painter, images, ::goTo) }
        }
    }
}

@Composable
private fun PreviewSlides(
    document: PostcardDocument,
    areas: List<CanvasArea>,
    pager: PagerState,
    painter: CanvasPainter,
    images: CanvasImages,
    onSlide: (Int) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val ratio = areas.first().let { it.width / it.height }
        // Whole pixels, so there is never a thin line between two slides.
        val width = with(LocalDensity.current) { minOf(maxWidth, maxHeight * ratio).roundToPx().toDp() }
        val beside = (maxWidth - width) / 2
        val dimmed = if (beside >= RoomForNeighbor) NEIGHBOR_ALPHA else 1f
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = beside.coerceAtLeast(0.dp)),
            pageSize = PageSize.Fixed(width),
            beyondViewportPageCount = 1,
        ) { page ->
            val name = document.slideDescription(page, areas, painter)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(width / ratio)
                    .graphicsLayer {
                        val away = pager.getOffsetDistanceInPages(page).absoluteValue.coerceAtMost(1f)
                        alpha = 1f - (1f - dimmed) * away
                    }.then(if (page == pager.currentPage) Modifier else Modifier.touchShortcut(page) { onSlide(page) })
                    .semantics { contentDescription = name }
                    .drawBehind { with(painter) { drawDocument(document, areas[page], images) } },
            )
        }
    }
}

/** Which slide this is and what is on it, from top to bottom. */
@Composable
private fun PostcardDocument.slideDescription(
    slide: Int,
    areas: List<CanvasArea>,
    painter: CanvasPainter,
): String {
    val onSlide = elements.filter { painter.area(it).overlaps(areas[slide]) }.sortedBy { painter.area(it).top }
    val names = onSlide.map { it.spokenName() }.filter(String::isNotBlank)
    val position = if (areas.size > 1) listOf(stringResource(Res.string.postcards_slide_number, slide + 1, areas.size)) else emptyList()
    return (position + names).joinToString()
}

/** Where the slide in view sits among the others. The slide itself says so to a screen reader. */
@Composable
private fun SlideDots(pager: PagerState) {
    val color = MaterialTheme.colorScheme.onMediaScrim
    Row(
        Modifier.background(MaterialTheme.colorScheme.mediaScrim, CircleShape).padding(Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(DotSize),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pager.pageCount) { page ->
            Box(
                Modifier
                    .size(DotSize)
                    .graphicsLayer {
                        val away = pager.getOffsetDistanceInPages(page).absoluteValue.coerceAtMost(1f)
                        alpha = 1f - (1f - OTHER_DOT_ALPHA) * away
                    }.background(color, CircleShape),
            )
        }
    }
}

private val DotSize = 6.dp
private val RoomForNeighbor = 24.dp
private const val NEIGHBOR_ALPHA = 0.35f
private const val OTHER_DOT_ALPHA = 0.4f
