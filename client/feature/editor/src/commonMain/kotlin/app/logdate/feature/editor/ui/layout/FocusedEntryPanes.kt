package app.logdate.feature.editor.ui.layout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis

@Suppress("ktlint:standard:function-naming")
@Composable
internal fun FocusedEntryPanes(
    focusedContent: @Composable () -> Unit,
    contextContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showContext = LocalEditorFocusPresentation.current.showSecondaryContext
    FoldableBookLayout(
        modifier = modifier.fillMaxSize(),
        minPaneWidth = 320.dp,
        startPane = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { focusedContent() } },
        endPane = { if (showContext) contextContent() },
        standardContent = {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) { focusedContent() }
                // A fraction of the row rather than a weight, so the focused pane follows the context as it grows and
                // shrinks instead of jumping when it finally leaves.
                Presence(visible = showContext, axis = PresenceAxis.Horizontal) {
                    Box(Modifier.fillMaxWidth(CONTEXT_PANE_FRACTION).fillMaxHeight()) { contextContent() }
                }
            }
        },
    )
}

/** The context pane's share of the row, matching the former 1 : 0.7 weights. */
private const val CONTEXT_PANE_FRACTION = 0.7f / 1.7f
