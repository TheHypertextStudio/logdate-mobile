package app.logdate.wear.v2.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.wear.v2.theme.MorphShape
import app.logdate.wear.v2.theme.WearShapes

/** Which of the theme's color families a [ShapeMark] is drawn in. */
enum class MarkTone {
    Primary,
    Secondary,
    Tertiary,
    Error,
    Quiet,
}

/**
 * A screen's mark: an expressive shape in one of the theme's container colors, holding an icon,
 * a number or a picture. Each state of a screen picks its own shape and tone, so two states are
 * told apart by outline and color before anyone reads a word.
 *
 * The mark grows out of a circle into its shape on arrival, turning as it settles on the expressive
 * spatial spring. When [shape] changes it morphs from the old outline to the new one, and [tone]
 * crossfades. With reduced motion, and in previews, it is drawn settled.
 */
@Composable
fun ShapeMark(
    shape: RoundedPolygon,
    tone: MarkTone,
    size: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val settled = rememberSettled()
    val (targetContainer, targetContent) = tone.colors()
    val spring = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val container by animateColorAsState(targetContainer, effects, label = "markContainer")
    val onContainer by animateColorAsState(targetContent, effects, label = "markContent")
    var from by remember { mutableStateOf(if (settled) shape else WearShapes.Circle) }
    var to by remember { mutableStateOf(shape) }
    val progress = remember { Animatable(if (settled) 1f else 0f) }
    LaunchedEffect(shape, settled) {
        if (shape !== to) {
            from = to
            to = shape
            progress.snapTo(0f)
        }
        if (settled) progress.snapTo(1f) else progress.animateTo(1f, spring)
    }
    val morph = remember(from, to) { Morph(from, to) }
    Box(
        modifier =
            modifier
                .size(size)
                .graphicsLayer {
                    val value = progress.value
                    rotationZ = ARRIVAL_TURN_DEGREES * (1f - value)
                    val scale = ARRIVAL_START_SCALE + (1f - ARRIVAL_START_SCALE) * value
                    scaleX = scale
                    scaleY = scale
                    // The spring overshoots, so the outline stops at the mark's own shape.
                    this.shape = MorphShape(morph, value.coerceIn(0f, 1f))
                    clip = true
                }.background(container),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.graphicsLayer { rotationZ = -ARRIVAL_TURN_DEGREES * (1f - progress.value) },
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides onContainer, content = { content() })
        }
    }
}

/**
 * A mark that keeps changing shape while it turns, for a wait whose end the watch can't predict:
 * saving, looking for the phone, loading. Drawn still in its first shape with reduced motion and in
 * previews.
 */
@Composable
fun LoadingMark(
    tone: MarkTone,
    size: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val settled = rememberSettled()
    val (targetContainer, targetContent) = tone.colors()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val container by animateColorAsState(targetContainer, effects, label = "loadingContainer")
    val onContainer by animateColorAsState(targetContent, effects, label = "loadingContent")
    val shapes = WearShapes.LoadingCycle
    val transition = rememberInfiniteTransition(label = "loadingMark")
    val cycle by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = if (settled) 0f else shapes.size.toFloat(),
            animationSpec =
                infiniteRepeatable(
                    tween(LOADING_STEP_MILLIS * shapes.size, easing = LinearEasing),
                    RepeatMode.Restart,
                ),
            label = "loadingCycle",
        )
    val morphs = remember { shapes.indices.map { index -> Morph(shapes[index], shapes[(index + 1) % shapes.size]) } }
    Box(
        modifier =
            modifier
                .size(size)
                .graphicsLayer {
                    val index = cycle.toInt() % shapes.size
                    val within = cycle - cycle.toInt()
                    rotationZ = cycle * LOADING_TURN_DEGREES
                    this.shape = MorphShape(morphs[index], settle(within))
                    clip = true
                }.background(container),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides onContainer, content = { content() })
    }
}

/** Holds each shape for a moment, then morphs quickly to the next. */
private fun settle(fraction: Float): Float = ((fraction - LOADING_HOLD) / (1f - LOADING_HOLD)).coerceIn(0f, 1f)

@Composable
private fun rememberSettled(): Boolean {
    val reduceMotion by rememberSystemReduceMotion()
    return LocalInspectionMode.current || reduceMotion
}

@Composable
private fun MarkTone.colors(): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (this) {
        MarkTone.Primary -> scheme.primaryContainer to scheme.onPrimaryContainer
        MarkTone.Secondary -> scheme.secondaryContainer to scheme.onSecondaryContainer
        MarkTone.Tertiary -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        MarkTone.Error -> scheme.errorContainer to scheme.onErrorContainer
        MarkTone.Quiet -> scheme.surfaceContainerHigh to scheme.onSurface
    }
}

private const val ARRIVAL_TURN_DEGREES = -40f
private const val ARRIVAL_START_SCALE = 0.72f
private const val LOADING_STEP_MILLIS = 650
private const val LOADING_TURN_DEGREES = 72f
private const val LOADING_HOLD = 0.45f
