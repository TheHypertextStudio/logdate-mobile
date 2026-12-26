package app.logdate.feature.postcards.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.pageLeft
import androidx.compose.ui.semantics.pageRight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.platform.rememberLogDateHaptics
import kotlin.math.roundToInt

/**
 * Finished slides to swipe through, drawn just like the saved images. They take over from the canvas of the screen
 * before, so opening them moves the slides that were already there.
 *
 * @param arrangement how the slides are laid out, read again whenever they move
 * @param slideName what a screen reader calls each slide
 * @param squeeze lets a pinch move the slides together and apart. Without it a pinch zooms.
 */
@Composable
internal fun SlidesSurface(
    document: PostcardDocument,
    scene: CanvasScene,
    slide: Int,
    painter: CanvasPainter,
    images: CanvasImages,
    viewport: CanvasViewportState,
    arrangement: () -> SlideArrangement,
    slideName: @Composable (Int) -> String,
    onSlide: (Int) -> Unit,
    modifier: Modifier = Modifier,
    squeeze: SlideSqueeze? = null,
) {
    var isTouched by remember { mutableStateOf(false) }
    val haptics = rememberLogDateHaptics()
    val setting = rememberSlideSetting()
    val snapLines = remember { SnapLines() }
    val subject = scene.subject(slide)
    val gestures =
        rememberUpdatedState(
            SurfaceGestures(
                document,
                painter,
                viewport,
                subject,
                arrangement,
                editing = null,
                onSlide,
                onTouch = { isTouched = it },
                snapLines,
                haptics,
                squeeze.takeIf { subject.slideCount > 1 },
            ),
        )
    FollowSlides(viewport, isHeld = isTouched) { gestures.value.rest }
    val phase = LocalScreenPhase.current
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .holdsSlides(viewport, isTouched, phase) { gestures.value.rest }
            .pointerInput(viewport) { detectSurfaceGestures { gestures.value } }
            .pointerInput(viewport) { detectNeighborTaps { gestures.value } }
            .semantics {
                pageLeft { (slide > 0).also { if (it) onSlide(slide - 1) } }
                pageRight { (slide < subject.slideCount - 1).also { if (it) onSlide(slide + 1) } }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (!phase.isLeaving) drawSlides(painter, scene, viewport.slides.current, images, setting)
        }
        scene.slides.forEachIndexed { index, area ->
            val name = slideName(index)
            Box(Modifier.placedOver(area, index, viewport.slides).semantics { contentDescription = name })
        }
    }
}

/** Goes to a slide beside the one in view when that is tapped. Any other tap is left to what is around the slides. */
private suspend fun PointerInputScope.detectNeighborTaps(gestures: () -> SurfaceGestures) =
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
        val now = gestures()
        val tapped = now.viewport.slideAt(up.position, now.subject) ?: return@awaitEachGesture
        if (tapped == now.subject.slide) return@awaitEachGesture
        up.consume()
        now.haptics.detentTick()
        now.onSlideChange(tapped)
    }

/** Lays this out over the slide [area] wherever that is on screen. */
private fun Modifier.placedOver(
    area: CanvasArea,
    index: Int,
    slides: SlidesPosition,
): Modifier =
    layout { measurable, constraints ->
        val place = slides.current.onScreen(area, index)
        val placeable = measurable.measure(Constraints.fixed(place.width.roundToInt(), place.height.roundToInt()))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(place.left.roundToInt(), place.top.roundToInt()) }
    }

/** The slides of this scene with [slide] in view. */
internal fun CanvasScene.subject(slide: Int): ViewportSubject =
    ViewportSubject(whole, whole.width / slides.size, slide.coerceIn(slides.indices))
