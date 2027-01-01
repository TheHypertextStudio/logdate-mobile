package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowRightAlt
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Rectangle
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.ShapeKind
import app.logdate.feature.postcards.model.StrokeSize
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_line_medium
import logdate.client.feature.postcards.generated.resources.postcards_line_thick
import logdate.client.feature.postcards.generated.resources.postcards_line_thin
import logdate.client.feature.postcards.generated.resources.postcards_shape_arrow
import logdate.client.feature.postcards.generated.resources.postcards_shape_circle
import logdate.client.feature.postcards.generated.resources.postcards_shape_line
import logdate.client.feature.postcards.generated.resources.postcards_shape_rectangle
import logdate.client.feature.postcards.generated.resources.postcards_tool_draw
import logdate.client.feature.postcards.generated.resources.postcards_tool_eraser
import logdate.client.feature.postcards.generated.resources.postcards_tool_highlighter
import logdate.client.feature.postcards.generated.resources.postcards_tool_pen
import org.jetbrains.compose.resources.stringResource

/** What a [DrawingChoices] changes. */
internal class DrawingActions(
    val onInk: (InkTool) -> Unit,
    val onShape: (ShapeKind) -> Unit,
    val onSize: (StrokeSize) -> Unit,
    val onColor: (String) -> Unit,
)

/** Chooses what dragging over the canvas draws. */
@Composable
internal fun DrawPanel(
    state: CanvasEditorState,
    actions: DrawingActions,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EditorPanelFrame(stringResource(Res.string.postcards_tool_draw), onDone, modifier) { DrawingChoices(state, actions) }
}

/** Pens, shapes and an eraser, how thick they draw and in which color. */
@Composable
internal fun DrawingChoices(
    state: CanvasEditorState,
    actions: DrawingActions,
) {
    val tool = state.drawingTool
    Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
        ScrollingRow {
            listOf(
                InkTool.PEN to Res.string.postcards_tool_pen,
                InkTool.HIGHLIGHTER to Res.string.postcards_tool_highlighter,
                InkTool.ERASER to Res.string.postcards_tool_eraser,
            ).forEach { (ink, label) ->
                val isSelected = if (ink == InkTool.ERASER) tool == DrawingTool.Eraser else tool == DrawingTool.Stroke(ink)
                FilterChip(selected = isSelected, onClick = { actions.onInk(ink) }, label = { Text(stringResource(label)) })
            }
            ShapeKind.entries.forEach { kind ->
                val name = stringResource(kind.label)
                FilterChip(
                    selected = tool == DrawingTool.Shape(kind),
                    onClick = { actions.onShape(kind) },
                    label = { Icon(kind.icon, contentDescription = name) },
                )
            }
        }
        Presence(visible = tool != DrawingTool.Eraser) {
            Column {
                Thicknesses(state.strokeSize, actions.onSize)
                ColorChoices(CanvasPalette.ink, state.strokeColor, actions.onColor)
            }
        }
    }
}

/** Dots as thick as the line they stand for. */
@Composable
private fun Thicknesses(
    selected: StrokeSize,
    onSelect: (StrokeSize) -> Unit,
) {
    Row(Modifier.selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        StrokeSize.entries.forEach { size ->
            val name = stringResource(size.label)
            val isSelected = size == selected
            val palette = MaterialTheme.colorScheme
            val chosen by animateFloatAsState(if (isSelected) 1f else 0f, MaterialTheme.motionScheme.fastEffectsSpec())
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(size) }
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .background(palette.secondaryContainer.copy(alpha = chosen), CircleShape),
                )
                Box(
                    Modifier
                        .size(size.dot)
                        .background(lerp(palette.onSurfaceVariant, palette.onSecondaryContainer, chosen), CircleShape),
                )
            }
        }
    }
}

private val StrokeSize.dot
    get() =
        when (this) {
            StrokeSize.THIN -> 4.dp
            StrokeSize.MEDIUM -> 9.dp
            StrokeSize.THICK -> 18.dp
        }

private val StrokeSize.label
    get() =
        when (this) {
            StrokeSize.THIN -> Res.string.postcards_line_thin
            StrokeSize.MEDIUM -> Res.string.postcards_line_medium
            StrokeSize.THICK -> Res.string.postcards_line_thick
        }

private val ShapeKind.label
    get() =
        when (this) {
            ShapeKind.RECTANGLE -> Res.string.postcards_shape_rectangle
            ShapeKind.CIRCLE -> Res.string.postcards_shape_circle
            ShapeKind.LINE -> Res.string.postcards_shape_line
            ShapeKind.ARROW -> Res.string.postcards_shape_arrow
        }

private val ShapeKind.icon
    get() =
        when (this) {
            ShapeKind.RECTANGLE -> Icons.Outlined.Rectangle
            ShapeKind.CIRCLE -> Icons.Outlined.Circle
            ShapeKind.LINE -> Icons.Outlined.HorizontalRule
            ShapeKind.ARROW -> Icons.AutoMirrored.Outlined.ArrowRightAlt
        }
