package app.logdate.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

private val FadingEdgeLength = 32.dp

/**
 * Fades content out toward whichever edge it can still scroll past.
 *
 * Put it before [androidx.compose.foundation.verticalScroll] in the chain, so the fade stays put while
 * the content moves under it. Each fade grows from nothing as the content scrolls away from its edge.
 */
fun Modifier.fadingEdges(scrollState: ScrollState): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val longest = FadingEdgeLength.toPx().coerceAtMost(size.height / 2)
            val above = scrollState.value.toFloat().coerceAtMost(longest)
            val below = (scrollState.maxValue - scrollState.value).toFloat().coerceAtMost(longest)
            if (above > 0f) {
                drawRect(
                    brush = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = above),
                    size = Size(size.width, above),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (below > 0f) {
                val top = size.height - below
                drawRect(
                    brush = Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = top, endY = size.height),
                    topLeft = Offset(0f, top),
                    size = Size(size.width, below),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
