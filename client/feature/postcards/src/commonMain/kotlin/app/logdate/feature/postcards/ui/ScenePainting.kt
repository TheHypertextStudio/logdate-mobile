package app.logdate.feature.postcards.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.PhotoPaper
import app.logdate.feature.postcards.model.PhotoSpread
import app.logdate.feature.postcards.model.paper
import app.logdate.shared.model.PhotoPresentation

/** Draws the part of [scene] inside [area], filling this scope. */
internal fun DrawScope.drawScene(
    painter: CanvasPainter,
    scene: CanvasScene,
    area: CanvasArea,
    images: CanvasImages,
) {
    val scale = size.width / area.width
    clipRect {
        withTransform({
            scale(scale, scale, Offset.Zero)
            translate(-area.left, -area.top)
        }) {
            drawBackdrop(painter, scene, images)
            scene.elements.forEach { drawPlaced(painter, it, images) }
        }
    }
}

/**
 * Draws the background of [scene]'s slides and what is drawn on it, in canvas units.
 *
 * @param unfinished a stroke or shape still being drawn on the background
 */
internal fun DrawScope.drawBackdrop(
    painter: CanvasPainter,
    scene: CanvasScene,
    images: CanvasImages,
    unfinished: CanvasElement? = null,
) {
    val whole = scene.whole.toRect()
    clipRect(whole.left, whole.top, whole.right, whole.bottom) {
        scene.backgrounds.forEach { layer ->
            withOpacity(layer.opacity, whole) { drawBackground(layer.background, whole, scene.slides, images) }
        }
        scene.drawing.forEach { drawPlaced(painter, it, images) }
        unfinished?.let { with(painter) { drawPlaced(it, images) } }
    }
}

private fun DrawScope.drawBackground(
    background: CanvasBackground,
    whole: Rect,
    slides: List<CanvasArea>,
    images: CanvasImages,
) {
    when (background) {
        is CanvasBackground.SolidColor -> {
            drawRect(parseColor(background.value), whole.topLeft, whole.size)
        }

        is CanvasBackground.Gradient -> {
            val stops = background.stops.map { it.position to parseColor(it.color) }.toTypedArray()
            if (stops.size >= 2) {
                drawRect(Brush.verticalGradient(*stops, startY = whole.top, endY = whole.bottom), whole.topLeft, whole.size)
            } else {
                drawRect(stops.firstOrNull()?.second ?: Color.White, whole.topLeft, whole.size)
            }
        }

        is CanvasBackground.Photo -> {
            val paper = parseColor(background.paper)
            drawRect(paper, whole.topLeft, whole.size)
            val picture = images.photo(background.mediaUri)
            val visibility = images.visibility(background.mediaUri)
            val areas = if (background.spread == PhotoSpread.ACROSS) listOf(whole) else slides.map { it.toRect() }
            areas.forEach { drawPicture(picture, it, crop = true, visibility = visibility, box = null) }
            drawRect(paper, whole.topLeft, whole.size, alpha = background.fade)
        }
    }
}

internal fun DrawScope.drawPlaced(
    painter: CanvasPainter,
    placed: SceneElement,
    images: CanvasImages,
) = with(painter) { atPlace(placed.element) { drawSceneElement(painter, placed, images) } }

/** Draws [placed] at the origin, as far as it has faded in and with as much of its paper as shows. */
internal fun DrawScope.drawSceneElement(
    painter: CanvasPainter,
    placed: SceneElement,
    images: CanvasImages,
) {
    val element = placed.element
    val size = painter.size(element)
    withOpacity(placed.opacity, Rect(Offset.Zero, Size(size.width, size.height)).inflate(LAYER_MARGIN)) {
        if (placed.paper == null || element !is CanvasElement.Photo) {
            with(painter) { drawElement(element, images) }
        } else {
            drawPhotoChangingPaper(painter, element, placed.paper, images)
        }
    }
}

/** The picture stays where it is while the paper around it comes or goes. */
private fun DrawScope.drawPhotoChangingPaper(
    painter: CanvasPainter,
    photo: CanvasElement.Photo,
    paper: Float,
    images: CanvasImages,
) {
    val border = PhotoPaper.around(photo.width).border
    val edge = if (photo.presentation == PhotoPresentation.Framed) border else 0f
    val framed = photo.copy(presentation = PhotoPresentation.Framed)
    val sheet = painter.size(framed)
    translate(edge, edge) {
        with(painter) { drawElement(photo.copy(presentation = PhotoPresentation.EdgeToEdge), images) }
        translate(-border, -border) {
            withOpacity(paper, Rect(Offset.Zero, Size(sheet.width, sheet.height)).inflate(LAYER_MARGIN)) {
                with(painter) { drawElement(framed, images) }
            }
        }
    }
}

/** Draws [content] as one faded picture, so what lies inside it never shows through itself. [bounds] holds all of it. */
internal inline fun DrawScope.withOpacity(
    opacity: Float,
    bounds: Rect,
    content: DrawScope.() -> Unit,
) {
    if (opacity <= 0f) return
    if (opacity >= 1f) return content()
    val canvas = drawContext.canvas
    canvas.saveLayer(bounds, Paint().apply { alpha = opacity })
    content()
    canvas.restore()
}

internal fun CanvasArea.toRect(): Rect = Rect(left, top, right, bottom)

/** Room for a paper's shadow and for strokes that are wider than their points. */
private const val LAYER_MARGIN = 24f
