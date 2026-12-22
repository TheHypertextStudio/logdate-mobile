@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import app.logdate.feature.print.stickers.CutSticker
import app.logdate.ui.platform.rememberLogDateHaptics
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.PrintedColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_peel
import logdate.client.feature.print.generated.resources.print_sticker
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * A sticker that comes off the paper as it is dragged, follows the finger once it is loose, and goes back when
 * it is let go.
 *
 * It ticks as it comes loose. With reduced motion it lifts off flat instead of folding over.
 *
 * @param onTouch called as soon as it is dragged
 */
@Composable
internal fun PeelingSticker(
    cut: CutSticker,
    name: String,
    onTouch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val drag = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val size = remember { mutableStateOf(Size.Zero) }
    val reduceMotion by rememberSystemReduceMotion()
    val peel by remember { derivedStateOf { Peel(size.value, drag.value) } }
    val isOff by remember { derivedStateOf { drag.value != Offset.Zero && (peel.isOff || reduceMotion) } }
    val lift by animateFloatAsState(if (isOff) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Sticker lift")
    val scope = rememberCoroutineScope()
    val settle = MaterialTheme.motionScheme.defaultSpatialSpec<Offset>()
    val slowly = MaterialTheme.motionScheme.slowSpatialSpec<Offset>()
    val haptics = rememberLogDateHaptics()
    val touch by rememberUpdatedState(onTouch)
    val label = name.ifBlank { stringResource(Res.string.print_sticker) }
    val peelLabel = stringResource(Res.string.print_peel)
    LaunchedEffect(haptics) {
        snapshotFlow {
            (
                peel.share.coerceAtMost(
                    Peel.OFF_SHARE,
                ) * TICKS
            ).toInt()
        }.distinctUntilChanged().drop(1).collect { haptics.detentTick() }
    }

    fun peelOnce(): Boolean {
        touch()
        scope.launch {
            drag.animateTo(Offset(size.value.width, -size.value.height) * 2f, slowly)
            drag.animateTo(Offset.Zero, slowly)
        }
        return true
    }
    Canvas(
        modifier
            .onSizeChanged { size.value = it.toSize() }
            .semantics {
                contentDescription = label
                customActions = listOf(CustomAccessibilityAction(peelLabel) { peelOnce() })
            }.pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { touch() },
                    onDragEnd = { scope.launch { drag.animateTo(Offset.Zero, settle) } },
                    onDragCancel = { scope.launch { drag.animateTo(Offset.Zero, settle) } },
                ) { change, by ->
                    change.consume()
                    scope.launch { drag.snapTo(drag.value + by) }
                }
            },
    ) {
        when {
            drag.value == Offset.Zero -> drawLyingSticker(cut)
            isOff -> drawLoose(cut, drag.value, lift)
            else -> drawPeeling(cut, peel)
        }
    }
}

/** The part that sticks lies flat, and the loose part is folded over it with its back up. */
private fun DrawScope.drawPeeling(
    cut: CutSticker,
    peel: Peel,
) {
    drawPath(cut.path(size), PrintedColors.peeledPaper)
    clipPath(peel.stuckSide()) { drawFitted(cut.image) }
    withTransform({ transform(peel.turnedOver()) }) {
        clipPath(peel.looseSide()) {
            translate(top = ShadowDrop.toPx()) { drawSilhouette(cut, PrintedColors.peelShadow) }
            drawSilhouette(cut, PrintedColors.stickerBack)
        }
    }
}

/** Off the paper, over its shadow, with its empty place left behind. */
private fun DrawScope.drawLoose(
    cut: CutSticker,
    at: Offset,
    lift: Float,
) {
    drawPath(cut.path(size), PrintedColors.peeledPaper)
    translate(at.x, at.y) {
        scale(1f + LIFTED_SCALE * lift) {
            translate(top = ShadowDrop.toPx() * (1f + lift)) { drawSilhouette(cut, PrintedColors.peelShadow) }
            drawFitted(cut.image)
        }
    }
}

private fun DrawScope.drawSilhouette(
    cut: CutSticker,
    color: Color,
) = drawImage(
    cut.image,
    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
    colorFilter = ColorFilter.tint(color, BlendMode.SrcIn),
)

private val ShadowDrop = 4.dp
private const val LIFTED_SCALE = 0.08f

/** How many times it ticks on its way off the paper. */
private const val TICKS = 12
