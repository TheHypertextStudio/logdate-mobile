@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.logdate.ui.platform.rememberSystemReduceMotion

/**
 * Room for a printed thing, which shrinks onto a large, slowly turning shape once it is ordered.
 *
 * @param content the thing. The modifier it gets does the shrinking.
 */
@Composable
internal fun CelebrationStage(
    isCelebrated: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxWithConstraintsScope.(Modifier) -> Unit,
) {
    val shrink by animateFloatAsState(
        if (isCelebrated) 1f else 0f,
        MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "Shrink onto shape",
    )
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        CelebrationShape({ shrink }, isTurning = isCelebrated, Modifier.size(minOf(maxWidth, maxHeight, ShapeMaxSize)))
        content(
            Modifier.graphicsLayer {
                scaleX = 1f - shrink * SHRINK
                scaleY = 1f - shrink * SHRINK
            },
        )
    }
}

/** The one big moment: a shape in the thing's own color that grows behind it and turns slowly. */
@Composable
private fun CelebrationShape(
    size: () -> Float,
    isTurning: Boolean,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by rememberSystemReduceMotion()
    val angle = remember { Animatable(0f) }
    LaunchedEffect(isTurning, reduceMotion) {
        if (isTurning && !reduceMotion) angle.animateTo(FULL_TURN, infiniteRepeatable(tween(TURN_MILLIS, easing = LinearEasing)))
    }
    Box(
        modifier
            .graphicsLayer {
                scaleX = size()
                scaleY = size()
                rotationZ = angle.value
            }.background(MaterialTheme.colorScheme.primary, MaterialShapes.Cookie9Sided.toShape()),
    )
}

private val ShapeMaxSize = 560.dp
private const val SHRINK = 0.34f
private const val FULL_TURN = 360f
private const val TURN_MILLIS = 48_000
