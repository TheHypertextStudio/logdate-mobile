package app.logdate.wear.v2.theme

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath

/**
 * The expressive shapes the watch draws its marks in, after Material 3 Expressive's shape library.
 * Each is normalized to the unit square, created once, and compared by identity, so a mark that
 * keeps its shape does not replay its arrival.
 */
object WearShapes {
    val Circle: RoundedPolygon = RoundedPolygon.circle(numVertices = 12).normalized()
    val Cookie9: RoundedPolygon = star(points = 9, innerRadius = 0.8f, rounding = 0.5f)
    val Cookie6: RoundedPolygon = star(points = 6, innerRadius = 0.75f, rounding = 0.5f)
    val Cookie4: RoundedPolygon = star(points = 4, innerRadius = 0.7f, rounding = 0.45f)
    val Sunny: RoundedPolygon = star(points = 8, innerRadius = 0.78f, rounding = 0.15f)
    val Burst: RoundedPolygon = star(points = 12, innerRadius = 0.7f, rounding = 0.12f)
    val Clover: RoundedPolygon = star(points = 4, innerRadius = 0.35f, rounding = 0.9f)
    val Flower: RoundedPolygon = star(points = 6, innerRadius = 0.5f, rounding = 0.6f)
    val Scallop: RoundedPolygon = star(points = 14, innerRadius = 0.88f, rounding = 0.6f)
    val Gem: RoundedPolygon =
        RoundedPolygon(numVertices = 6, rounding = CornerRounding(radius = 0.3f)).normalized()

    /** The shapes a loading mark cycles through, in order. */
    val LoadingCycle: List<RoundedPolygon> = listOf(Cookie9, Flower, Sunny, Clover, Cookie4)

    private fun star(
        points: Int,
        innerRadius: Float,
        rounding: Float,
    ): RoundedPolygon =
        RoundedPolygon
            .star(
                numVerticesPerRadius = points,
                innerRadius = innerRadius,
                rounding = CornerRounding(radius = rounding),
                innerRounding = CornerRounding(radius = rounding),
            ).normalized()
}

/** A [RoundedPolygon] stretched over the shape's bounds. */
class PolygonShape(
    polygon: RoundedPolygon,
) : Shape {
    private val morph = Morph(polygon, polygon)

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = morphOutline(morph, 0f, size)
}

/**
 * [morph]'s outline at [progress], stretched over the shape's bounds. A new instance per frame is
 * what tells a layer its outline changed.
 */
data class MorphShape(
    private val morph: Morph,
    private val progress: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = morphOutline(morph, progress, size)
}

private fun morphOutline(
    morph: Morph,
    progress: Float,
    size: Size,
): Outline {
    val path = morph.toPath(progress, android.graphics.Path()).asComposePath()
    path.transform(Matrix().apply { scale(size.width, size.height) })
    return Outline.Generic(path)
}
