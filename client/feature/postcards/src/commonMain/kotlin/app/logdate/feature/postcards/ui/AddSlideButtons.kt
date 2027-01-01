package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.common.buttonRole
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_add_slide_after
import logdate.client.feature.postcards.generated.resources.postcards_add_slide_before
import org.jetbrains.compose.resources.stringResource

/**
 * A small plus where every slide begins and where the last one ends, which adds a slide there.
 *
 * They sit on the bottom edge of the slides, half under it, where they cover the least of a picture.
 *
 * @param onAdd gets the position the new slide takes
 */
@Composable
internal fun AddSlideButtons(
    scene: CanvasScene,
    viewport: CanvasViewportState,
    onAdd: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val areas = scene.slides
    val whole = scene.whole
    // A slide that is opening or closing brings its plus along with its edge.
    val edges = areas.map { Offset(it.left, it.bottom) } + Offset(whole.right, whole.bottom)
    Box(modifier.fillMaxSize()) {
        edges.forEachIndexed { index, edge ->
            val name =
                if (index < areas.size) {
                    stringResource(Res.string.postcards_add_slide_before, index + 1)
                } else {
                    stringResource(Res.string.postcards_add_slide_after, areas.size)
                }
            Box(
                Modifier
                    .offset { (viewport.toScreen(edge) - Offset(TouchSize.toPx(), TouchSize.toPx()) / 2f).round() }
                    .size(TouchSize),
                contentAlignment = Alignment.Center,
            ) {
                IconTooltip(name) {
                    Surface(
                        onClick = { onAdd(index) },
                        modifier = Modifier.buttonRole().size(ButtonSize),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = PanelElevation,
                    ) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Add, name, Modifier.size(IconSize)) }
                    }
                }
            }
        }
    }
}

private val TouchSize = 48.dp
private val ButtonSize = 28.dp
private val IconSize = 18.dp
