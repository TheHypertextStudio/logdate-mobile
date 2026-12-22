package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.GuideLine
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.linesOn
import app.logdate.ui.platform.LogDateHaptics
import app.logdate.ui.theme.onMediaScrim

/** The grid and margins over every slide. They are never part of the exported image. */
@Composable
internal fun GuideOverlay(
    document: PostcardDocument,
    guides: Set<CanvasGuide>,
    viewport: CanvasViewportState,
) {
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val grid by animateFloatAsState(if (CanvasGuide.GRID in guides) GUIDE_ALPHA else 0f, spec)
    val margins by animateFloatAsState(if (CanvasGuide.MARGINS in guides) GUIDE_ALPHA else 0f, spec)
    val tint = MaterialTheme.colorScheme.onMediaScrim
    val slides = document.guidedSlides()
    Canvas(Modifier.fillMaxSize()) {
        mapOf(CanvasGuide.GRID to grid, CanvasGuide.MARGINS to margins)
            .filterValues { it > 0f }
            .entries
            .groupBy({ it.value }, { it.key })
            .forEach { (alpha, shown) -> drawGuides(shown.toSet().linesOn(slides), viewport, tint, alpha) }
    }
}

/** The lines a dragged item sits on. They fade out when it leaves them. */
@Composable
internal fun SnapLineOverlay(
    snapLines: SnapLines,
    viewport: CanvasViewportState,
) {
    val alpha by animateFloatAsState(if (snapLines.isShown) SNAP_LINE_ALPHA else 0f, MaterialTheme.motionScheme.fastEffectsSpec())
    val tint = MaterialTheme.colorScheme.onMediaScrim
    Canvas(Modifier.fillMaxSize()) { drawGuides(snapLines.lines, viewport, tint, alpha) }
}

/** A tick when an edge dragged by hand reaches one of the usual sizes, such as 4:5. */
@Composable
internal fun PresetTick(
    frame: CanvasFrame,
    isDragged: Boolean,
    haptics: LogDateHaptics,
) {
    val dragged by rememberUpdatedState(isDragged)
    LaunchedEffect(frame.size) { if (dragged && frame.size in CanvasSize.presets) haptics.detentTick() }
}

/**
 * Draws [lines] as thin, see-through lines that shift what is under them away from [tint], a light color. They
 * come out darker on light paper and lighter on dark pictures, and the picture still shows through.
 *
 * All of them are one path, so two lines that cross don't leave a dot.
 */
private fun DrawScope.drawGuides(
    lines: List<GuideLine>,
    viewport: CanvasViewportState,
    tint: Color,
    alpha: Float,
) {
    if (alpha == 0f) return
    val path = Path()
    lines.forEach { line ->
        val from = viewport.toScreen(if (line.isVertical) Offset(line.position, line.from) else Offset(line.from, line.position))
        val to = viewport.toScreen(if (line.isVertical) Offset(line.position, line.to) else Offset(line.to, line.position))
        path.moveTo(from.x, from.y)
        path.lineTo(to.x, to.y)
    }
    drawPath(path, tint, alpha, Stroke(GuideWidth.toPx()), blendMode = BlendMode.Difference)
}

private val GuideWidth = 1.dp
private const val GUIDE_ALPHA = 0.3f
private const val SNAP_LINE_ALPHA = 0.8f
