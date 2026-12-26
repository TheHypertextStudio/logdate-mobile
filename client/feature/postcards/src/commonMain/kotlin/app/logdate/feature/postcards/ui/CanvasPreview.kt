package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.adaptive.HingeAwareOverlay
import app.logdate.ui.media.ImmersivePreview
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberLogDateHaptics
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaScrim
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
 * The slides grow from where [slides] says they are, and go back there from wherever they are when it closes.
 *
 * @param slide the slide in view
 * @param onSlide called to show another one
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
    slides: SlidesPosition = remember { SlidesPosition() },
) {
    val scene = remember(document, painter) { CanvasScene.of(document, painter) }
    val count = scene.slides.size
    val viewport = rememberCanvasViewportState(slides)
    val haptics = rememberLogDateHaptics()
    val pulled = remember { Animatable(0f) }
    val roomToDim = with(LocalDensity.current) { RoomForNeighbor.toPx() }
    val arrangement =
        SlideArrangement(margin = 0f, surroundings = 0f, isCentered = true, dim = 1f - NEIGHBOR_ALPHA, roomToDim = roomToDim)

    fun goTo(next: Int) {
        if (next !in scene.slides.indices || next == slide) return
        haptics.detentTick()
        onSlide(next)
    }

    ImmersivePreview(
        onClose = {
            // The next screen has the slides where the swipe down left them.
            slides.moveBy(Offset(0f, pulled.value))
            onClose()
        },
        modifier = modifier,
        ground = Color.Transparent,
        pulled = pulled,
        onKey = { event ->
            when (event.key) {
                Key.DirectionLeft -> goTo(slide - 1)
                Key.DirectionRight -> goTo(slide + 1)
                else -> return@ImmersivePreview false
            }
            true
        },
        overlay = {
            HingeAwareOverlay(Modifier.fadesWithControls()) {
                Presence(
                    visible = count > 1,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                            .padding(Spacing.lg),
                    axis = PresenceAxis.None,
                ) { SlideDots(count) { viewport.slideProgress(scene.subject(slide)) } }
            }
        },
    ) {
        HingeAwareOverlay {
            SlidesSurface(
                document = document,
                scene = scene,
                slide = slide,
                painter = painter,
                images = images,
                viewport = viewport,
                arrangement = { arrangement },
                slideName = { document.slideDescription(it, scene.slides, painter) },
                onSlide = onSlide,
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
private fun SlideDots(
    count: Int,
    progress: () -> Float,
) {
    val color = MaterialTheme.colorScheme.onMediaScrim
    Row(
        Modifier.background(MaterialTheme.colorScheme.mediaScrim, CircleShape).padding(Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(DotSize),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            Box(
                Modifier
                    .size(DotSize)
                    .graphicsLayer {
                        val away = (progress() - index).absoluteValue.coerceAtMost(1f)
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
