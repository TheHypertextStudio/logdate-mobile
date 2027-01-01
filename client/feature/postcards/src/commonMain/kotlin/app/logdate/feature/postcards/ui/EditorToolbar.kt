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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.motion.ContentSwap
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
 * @param change what happens to it when another screen takes over
 * @param isVertical stands along the side of the canvas instead of lying under it
 */
@Composable
internal fun EditorToolbar(
    actions: List<EditorAction>,
    change: SurfaceChange,
    modifier: Modifier = Modifier,
    isVertical: Boolean = false,
) = Box(modifier, contentAlignment = Alignment.Center) {
    ControlSurface(
        Unit,
        contentKey = { it },
        look = { toolbarLook(isForSelection = false) },
        change,
    ) { ToolbarActions(actions, isVertical) }
}

/** The look of a toolbar, colored while its actions are for the selected item. */
@Composable
internal fun toolbarLook(isForSelection: Boolean): SurfaceLook =
    if (isForSelection) {
        val colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
        SurfaceLook(colors.toolbarContainerColor, colors.toolbarContentColor, ToolbarCorner)
    } else {
        SurfaceLook(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.colorScheme.onSurface, ToolbarCorner)
    }

/** The buttons of a toolbar, for a surface that floats. */
@Composable
internal fun ToolbarActions(
    actions: List<EditorAction>,
    isVertical: Boolean = false,
    isForSelection: Boolean = false,
) {
    // The surface around it has the color and the shadow, so that it can turn into a panel.
    val colors =
        FloatingToolbarDefaults.standardFloatingToolbarColors(
            toolbarContainerColor = Color.Transparent,
            toolbarContentColor = LocalContentColor.current,
        )
    BoxWithConstraints(contentAlignment = Alignment.Center) {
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
                expandedShadowElevation = 0.dp,
            ) { buttons() }
        } else {
            HorizontalFloatingToolbar(
                expanded = true,
                colors = colors,
                contentPadding = padding,
                expandedShadowElevation = 0.dp,
            ) { buttons() }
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
        ) { ContentSwap(action.icon) { Icon(it, action.label) } }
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

/** Half as high as the toolbar, which makes its ends round. */
private val ToolbarCorner = 32.dp
