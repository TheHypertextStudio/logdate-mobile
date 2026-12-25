@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.postcards.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalFloatingToolbar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_more
import org.jetbrains.compose.resources.stringResource

/**
 * One action in a toolbar.
 *
 * @param isMain the one action that stands out. A toolbar has at most one.
 */
internal data class EditorAction(
    val icon: ImageVector,
    val label: String,
    val isSelected: Boolean = false,
    val isEnabled: Boolean = true,
    val isMain: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Material's floating toolbar, no longer than its actions. Actions that don't fit go in a menu at its end.
 *
 * @param isVertical stands along the side of the canvas instead of lying under it
 * @param isForSelection colored to show that the actions are for the selected item
 */
@Composable
internal fun EditorToolbar(
    actions: List<EditorAction>,
    modifier: Modifier = Modifier,
    isVertical: Boolean = false,
    isForSelection: Boolean = false,
) {
    val colors =
        if (isForSelection) {
            FloatingToolbarDefaults.vibrantFloatingToolbarColors()
        } else {
            FloatingToolbarDefaults.standardFloatingToolbarColors(toolbarContainerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val length = if (isVertical) maxHeight else maxWidth
        val capacity = ((length - ToolbarPadding * 2) / ActionSize).toInt()
        val (shown, hidden) = actions.splitAt(if (actions.size <= capacity) actions.size else (capacity - 1).coerceAtLeast(1))
        val buttons: @Composable () -> Unit = {
            shown.forEach { ToolbarButton(it, isVertical, isForSelection) }
            Presence(visible = hidden.isNotEmpty(), axis = PresenceAxis.None) { OverflowMenu(hidden, isVertical) }
        }
        val padding = PaddingValues(ToolbarPadding)
        @StaticBranch(StaticBranchReason.LayoutStructure)
        if (isVertical) {
            VerticalFloatingToolbar(
                expanded = true,
                colors = colors,
                contentPadding = padding,
                expandedShadowElevation = PanelElevation,
            ) { buttons() }
        } else {
            HorizontalFloatingToolbar(
                expanded = true,
                colors = colors,
                contentPadding = padding,
                expandedShadowElevation = PanelElevation,
            ) {
                buttons()
            }
        }
    }
}

@Composable
private fun ToolbarButton(
    action: EditorAction,
    isVertical: Boolean,
    isForSelection: Boolean,
) {
    val palette = MaterialTheme.colorScheme
    val container by animateColorAsState(
        when {
            action.isMain -> palette.primary
            !action.isSelected -> palette.secondaryContainer.copy(alpha = 0f)
            isForSelection -> palette.surfaceContainer
            else -> palette.secondaryContainer
        },
        MaterialTheme.motionScheme.fastEffectsSpec(),
    )
    val content by animateColorAsState(
        when {
            action.isMain -> palette.onPrimary
            !action.isSelected -> LocalContentColor.current
            isForSelection -> palette.onSurface
            else -> palette.onSecondaryContainer
        },
        MaterialTheme.motionScheme.fastEffectsSpec(),
    )
    IconTooltip(action.label, isBeside = isVertical) {
        IconButton(
            onClick = action.onClick,
            enabled = action.isEnabled,
            shapes = IconButtonDefaults.shapes(),
            colors =
                IconButtonDefaults.iconButtonColors(
                    containerColor = container,
                    contentColor = content,
                    disabledContainerColor = if (action.isMain) palette.onSurface.copy(alpha = 0.1f) else container,
                ),
            modifier = Modifier.semantics { selected = action.isSelected },
        ) { Icon(action.icon, action.label) }
    }
}

/** The actions there is no room for, by name. */
@Composable
private fun OverflowMenu(
    actions: List<EditorAction>,
    isVertical: Boolean,
) {
    var isOpen by remember { mutableStateOf(false) }
    val name = stringResource(Res.string.postcards_more)
    Box {
        IconTooltip(name, isBeside = isVertical) {
            IconButton(onClick = { isOpen = true }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.MoreVert, name) }
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    leadingIcon = { Icon(action.icon, contentDescription = null, Modifier.size(24.dp)) },
                    enabled = action.isEnabled,
                    onClick = {
                        isOpen = false
                        action.onClick()
                    },
                )
            }
        }
    }
}

private fun List<EditorAction>.splitAt(count: Int): Pair<List<EditorAction>, List<EditorAction>> = take(count) to drop(count)

private val ToolbarPadding = 8.dp
private val ActionSize = 48.dp
