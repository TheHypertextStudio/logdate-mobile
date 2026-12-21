@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.detail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.workspace.LocalWorkspacePlaybackInsets

internal val LocalRewindInStackCard = staticCompositionLocalOf { false }

internal val LocalRewindInitialPanelIndex = staticCompositionLocalOf { 0 }

@OptIn(ExperimentalSharedTransitionApi::class)
internal val LocalRewindSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

internal val LocalRewindAnimatedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

internal fun rewindPanelSharedKey(panelIndex: Int): String = "rewind-panel-card-$panelIndex"

/** Full scene backdrop and a separate, centered region for the complete memory object. */
@Composable
fun RewindMemoryStage(
    modifier: Modifier = Modifier,
    content: @Composable (Dp) -> Unit,
) {
    val inStackCard = LocalRewindInStackCard.current
    val insets = LocalWorkspacePlaybackInsets.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val safeTop = if (inStackCard) 0.dp else with(density) { insets.getTop(this).toDp() }
    val safeBottom = if (inStackCard) 0.dp else with(density) { insets.getBottom(this).toDp() }
    val safeLeft = if (inStackCard) 0.dp else with(density) { insets.getLeft(this, direction).toDp() }
    val safeRight = if (inStackCard) 0.dp else with(density) { insets.getRight(this, direction).toDp() }
    val top = if (inStackCard) 0.dp else maxOf(safeTop + 60.dp, LocalRewindChromeHeight.current + 12.dp)
    val bottom = if (inStackCard) 0.dp else safeBottom + 112.dp
    val stageModifier = if (inStackCard) modifier else modifier.fillMaxSize().background(Color.Black)
    BoxWithConstraints(stageModifier, contentAlignment = Alignment.Center) {
        val regionHeight =
            if (inStackCard) {
                maxHeight.coerceAtLeast(1.dp)
            } else {
                minOf(maxHeight * 0.82f, (maxHeight - top - bottom).coerceAtLeast(1.dp))
            }
        val regionWidth =
            if (inStackCard) {
                maxWidth.coerceAtLeast(1.dp)
            } else {
                minOf(maxWidth * 0.76f, (maxWidth - safeLeft - safeRight).coerceAtLeast(1.dp))
            }
        val outerBoxModifier =
            if (inStackCard) {
                Modifier
            } else {
                Modifier.fillMaxSize().absolutePadding(left = safeLeft, right = safeRight, top = top, bottom = bottom)
            }
        val innerBoxModifier =
            if (inStackCard) {
                Modifier.widthIn(max = regionWidth).heightIn(max = regionHeight)
            } else {
                Modifier.widthIn(max = regionWidth).fillMaxWidth().heightIn(max = regionHeight)
            }
        Box(outerBoxModifier, contentAlignment = Alignment.Center) {
            Box(innerBoxModifier, contentAlignment = Alignment.Center) { content(regionHeight) }
        }
    }
}
