package app.logdate.wear.v2.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import app.logdate.ui.common.headingText

/**
 * A state that has something to say: a [ShapeMark] with an icon, then one short line. Empty lists,
 * failures, waits and confirmations all use it, each in its own shape and tone, so the state reads
 * at a glance before the words do.
 */
@Composable
fun StatusMessage(
    text: String,
    icon: ImageVector,
    shape: RoundedPolygon,
    tone: MarkTone,
    modifier: Modifier = Modifier,
    markSize: Dp = STATUS_MARK_SIZE,
    live: Boolean = false,
) {
    StatusLayout(text = text, modifier = modifier, live = live) {
        ShapeMark(shape = shape, tone = tone, size = markSize) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(markSize * ICON_FRACTION))
        }
    }
}

/**
 * [StatusMessage] on one line, the mark beside the text, for a state that has actions right under
 * it (Saved, with Undo and the feelings) so they stay on a round screen without scrolling.
 */
@Composable
fun StatusLine(
    text: String,
    icon: ImageVector,
    shape: RoundedPolygon,
    tone: MarkTone,
    modifier: Modifier = Modifier,
    markSize: Dp = LINE_MARK_SIZE,
    live: Boolean = false,
) {
    Row(
        modifier =
            modifier.fillMaxWidth().padding(horizontal = TEXT_INSET).semantics {
                if (live) liveRegion = LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(GAP, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShapeMark(shape = shape, tone = tone, size = markSize) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(markSize * ICON_FRACTION))
        }
        Text(text = text, style = MaterialTheme.typography.titleSmall)
    }
}

/** [StatusMessage] for a wait with no known end: the mark keeps changing shape until it is over. */
@Composable
fun LoadingMessage(
    text: String,
    icon: ImageVector,
    tone: MarkTone,
    modifier: Modifier = Modifier,
    markSize: Dp = STATUS_MARK_SIZE,
) {
    StatusLayout(text = text, modifier = modifier, live = true) {
        LoadingMark(tone = tone, size = markSize) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(markSize * ICON_FRACTION))
        }
    }
}

@Composable
private fun StatusLayout(
    text: String,
    modifier: Modifier,
    live: Boolean,
    mark: @Composable () -> Unit,
) {
    Column(
        modifier =
            modifier.fillMaxWidth().padding(horizontal = TEXT_INSET).semantics {
                if (live) liveRegion = LiveRegionMode.Polite
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GAP),
    ) {
        mark()
        Text(
            text = text,
            modifier = Modifier.headingText().fillMaxWidth(),
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
        )
    }
}

private val STATUS_MARK_SIZE = 56.dp
private val LINE_MARK_SIZE = 32.dp
private const val ICON_FRACTION = 0.46f
private val GAP = 8.dp
private val TEXT_INSET = 4.dp
