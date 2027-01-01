package app.logdate.feature.postcards.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasArea
import kotlin.math.abs

/** Draws what lies around the slides: their shadow, the lines between them, and the dark over the ones at the sides. */
internal class SlideSetting(
    val ground: Color,
    val seam: Color,
    val seamShade: Color,
    val dark: Color,
    val shadow: Painter,
)

@Composable
internal fun rememberSlideSetting(): SlideSetting {
    val palette = MaterialTheme.colorScheme
    val shadow = Shadow(radius = 16.dp, color = palette.scrim, offset = DpOffset(0.dp, 4.dp), alpha = SHADOW_ALPHA)
    val context = LocalGraphicsContext.current.shadowContext
    val shadowPainter = remember(shadow, context) { context.createDropShadowPainter(RectangleShape, shadow) }
    return remember(palette, shadowPainter) {
        SlideSetting(palette.surfaceContainer, palette.surface, palette.onSurface, palette.scrim, shadowPainter)
    }
}

/** The slide [area] on screen, where it is the one at [index]. */
internal fun ViewportPosition.onScreen(
    area: CanvasArea,
    index: Int,
): Rect {
    val left = offset.x + area.left * scale + index * gap
    val top = offset.y + area.top * scale
    return Rect(left, top, left + area.width * scale, top + area.height * scale)
}

/** Whether these slides are one canvas, with nothing drawn between or over them that isn't on it. */
internal val ViewportPosition.isOneCanvas: Boolean get() = gap <= 0f && dim <= 0f

/** Draws the slides of [scene] at [position], each cut to its own edges when they lie apart. */
internal fun DrawScope.drawSlides(
    painter: CanvasPainter,
    scene: CanvasScene,
    position: ViewportPosition,
    images: CanvasImages,
    setting: SlideSetting,
) {
    val window = Rect(Offset.Zero, size)
    withOpacity((1f - OUTSIDE_FADE) * position.surroundings, window) {
        withTransform({
            translate(position.offset.x, position.offset.y)
            scale(position.scale, position.scale, Offset.Zero)
        }) { scene.elements.forEach { drawPlaced(painter, it, images) } }
    }
    val whole = position.onScreen(scene.whole, index = 0)
    val slides = scene.slides.mapIndexed { index, area -> position.onScreen(area, index) }
    if (position.gap <= 0f) {
        drawSlideShadow(whole, setting)
        inset(whole) { drawScene(painter, scene, scene.whole, images) }
        drawSeams(scene, position, setting)
    } else {
        val shown = slides.withIndex().filter { (_, slide) -> slide.overlaps(window.inflate(ShadowReach.toPx())) }
        shown.forEach { (_, slide) -> drawSlideShadow(slide, setting) }
        shown.forEach { (index, slide) -> inset(slide) { drawScene(painter, scene, scene.slides[index], images) } }
    }
    if (position.dim <= 0f) return
    slides.forEach { slide ->
        val away = abs(slide.center.x - window.center.x) / (slide.width + position.gap)
        drawRect(setting.dark, slide.topLeft, slide.size, alpha = position.dim * away.coerceAtMost(1f))
    }
}

private fun DrawScope.inset(
    area: Rect,
    content: DrawScope.() -> Unit,
) = inset(area.left, area.top, size.width - area.right, size.height - area.bottom, content)

/** Covers what lies outside [slides] with most of [ground], so it can be seen but not mistaken for a part of them. */
internal fun DrawScope.fadeOutside(
    slides: Rect,
    position: ViewportPosition,
    ground: Color,
) {
    val around =
        Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addRect(slides)
        }
    drawPath(around, ground, alpha = 1f - (1f - OUTSIDE_FADE) * position.surroundings)
}

/** Marks where one slide ends and the next begins. */
internal fun DrawScope.drawSeams(
    scene: CanvasScene,
    position: ViewportPosition,
    setting: SlideSetting,
) {
    if (position.surroundings <= 0f) return
    val dashes = SeamDash.toPx().let { PathEffect.dashPathEffect(floatArrayOf(it, it)) }
    scene.slides.drop(1).forEach { area ->
        // The line comes with the slide after it as that opens.
        val shown = ((scene.whole.right - area.left) / area.width).coerceIn(0f, 1f) * position.surroundings.coerceIn(0f, 1f)
        val slide = position.onScreen(area, index = 0)
        drawLine(setting.seamShade, slide.topLeft, slide.bottomLeft, SeamWidth.toPx(), alpha = SEAM_SHADE * shown)
        drawLine(setting.seam, slide.topLeft, slide.bottomLeft, SeamWidth.toPx(), pathEffect = dashes, alpha = shown)
    }
}

/** Lifts [slide] off the ground. Only the part near the screen, however long a carousel is. */
internal fun DrawScope.drawSlideShadow(
    slide: Rect,
    setting: SlideSetting,
) {
    val lifted = slide.intersect(Rect(Offset.Zero, size).inflate(ShadowReach.toPx()))
    if (lifted.isEmpty) return
    clipRect(slide.left, slide.top, slide.right, slide.bottom, ClipOp.Difference) {
        translate(lifted.left, lifted.top) { with(setting.shadow) { draw(Size(lifted.width, lifted.height)) } }
    }
}

private val ShadowReach = 48.dp
private val SeamWidth = 1.dp
private val SeamDash = 5.dp
private const val OUTSIDE_FADE = 0.86f
private const val SEAM_SHADE = 0.35f
private const val SHADOW_ALPHA = 0.28f
