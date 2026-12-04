@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.ui.step

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import app.logdate.ui.platform.rememberSystemReduceMotion

/** Which of the theme's three accent families a [StepHero] is drawn in. */
enum class StepMarkTone {
    Primary,
    Secondary,
    Tertiary,
}

/**
 * The shape and color of one step's [StepHero].
 *
 * Each step of a flow picks its own, so two steps are told apart by their outline and color as
 * well as by their icon. [polygon] is one of [MaterialShapes], which are created once, so two marks
 * made from the same shape and tone are equal and a recomposition does not replay the arrival.
 */
data class StepMark(
    val polygon: RoundedPolygon,
    val tone: StepMarkTone = StepMarkTone.Primary,
) {
    companion object {
        /** The mark a step gets when it does not choose one. */
        val Default: StepMark = StepMark(MaterialShapes.Cookie9Sided)
    }
}

private const val ARRIVAL_TURN_DEGREES = -40f
private const val ARRIVAL_START_SCALE = 0.72f

/**
 * A step's mark: an expressive [StepMark] shape holding an icon, a monogram, or a similar sign.
 *
 * When the step appears the mark grows out of a circle into its own shape, turning as it settles on
 * the expressive spatial spring. With reduced motion, and in previews, it is drawn settled.
 */
@Composable
internal fun StepMarkSurface(
    mark: StepMark,
    size: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val (container, onContainer) = mark.tone.colors()
    val reduceMotion by rememberSystemReduceMotion()
    val settled = LocalInspectionMode.current || reduceMotion
    val arrival = remember(mark) { Animatable(if (settled) 1f else 0f) }
    val spring = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(mark, settled) {
        if (settled) arrival.snapTo(1f) else arrival.animateTo(1f, spring)
    }
    val morph = remember(mark) { Morph(MaterialShapes.Circle.normalized(), mark.polygon.normalized()) }
    Box(
        modifier =
            modifier
                .size(size)
                .graphicsLayer {
                    val progress = arrival.value
                    rotationZ = ARRIVAL_TURN_DEGREES * (1f - progress)
                    val scale = ARRIVAL_START_SCALE + (1f - ARRIVAL_START_SCALE) * progress
                    scaleX = scale
                    scaleY = scale
                    // The spring overshoots, so the outline stops at the mark's own shape.
                    shape = MorphShape(morph, progress.coerceIn(0f, 1f))
                    clip = true
                }.background(container),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.graphicsLayer { rotationZ = -ARRIVAL_TURN_DEGREES * (1f - arrival.value) },
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides onContainer) {
                content()
            }
        }
    }
}

@Composable
private fun StepMarkTone.colors(): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (this) {
        StepMarkTone.Primary -> scheme.primaryContainer to scheme.onPrimaryContainer
        StepMarkTone.Secondary -> scheme.secondaryContainer to scheme.onSecondaryContainer
        StepMarkTone.Tertiary -> scheme.tertiaryContainer to scheme.onTertiaryContainer
    }
}

/**
 * [morph]'s outline at [progress], stretched over the shape's bounds. Both ends of the morph are
 * normalized to the unit square. A new instance per frame of the arrival is what tells the layer
 * its outline changed.
 */
private data class MorphShape(
    private val morph: Morph,
    private val progress: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val path = morph.toPath(progress, Path())
        path.transform(Matrix().apply { scale(size.width, size.height) })
        return Outline.Generic(path)
    }
}
