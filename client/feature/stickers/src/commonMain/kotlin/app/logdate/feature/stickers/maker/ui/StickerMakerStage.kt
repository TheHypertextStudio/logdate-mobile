@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.stickers.maker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.theme.Spacing

/**
 * The maker's working layout: the photo or sticker, and the controls for the current step.
 *
 * It responds only to its panel's bounds. A panel at least 720dp wide puts the controls in a
 * 360dp column beside the preview, so neither column is narrow; anything smaller stacks the
 * controls under the preview and lets them scroll within at most 55% of the height, so large
 * text never pushes the preview off screen.
 */
@Composable
internal fun StickerMakerStage(
    preview: @Composable BoxScope.() -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val scrolling = Modifier.verticalScroll(rememberScrollState()).padding(Spacing.lg)
        val stackedControlsMaxHeight = maxHeight * CONTROLS_MAX_HEIGHT_FRACTION
        ContentSwap(targetState = maxWidth >= SIDE_BY_SIDE_MIN_WIDTH, modifier = Modifier.fillMaxSize()) { sideBySide ->
            if (sideBySide) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight().padding(Spacing.lg), contentAlignment = Alignment.Center, content = preview)
                    Column(
                        Modifier.width(CONTROLS_WIDTH).fillMaxHeight().then(scrolling),
                        verticalArrangement = Arrangement.spacedBy(Spacing.md),
                        content = controls,
                    )
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(Spacing.lg), contentAlignment = Alignment.Center, content = preview)
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = stackedControlsMaxHeight).then(scrolling),
                        verticalArrangement = Arrangement.spacedBy(Spacing.md),
                        content = controls,
                    )
                }
            }
        }
    }
}

private val SIDE_BY_SIDE_MIN_WIDTH = 720.dp
private val CONTROLS_WIDTH = 360.dp
private const val CONTROLS_MAX_HEIGHT_FRACTION = 0.55f
