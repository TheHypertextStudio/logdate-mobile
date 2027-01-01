@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.motion

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset

/*
 * Something that is partly see-through is drawn into a layer the size of its bounds, which cuts off whatever it
 * draws outside them. A floating button would lose its shadow for as long as it fades and get it back on a single
 * frame. ShadowRoom makes the layer larger than what is in it, and withoutShadowRoom keeps that from the layout.
 */

/** Lays [content] out with [space] around it for shadows. Goes inside the fading layer. */
@Composable
internal fun ShadowRoom(
    space: Dp,
    content: @Composable () -> Unit,
) {
    Layout(content) { measurables, constraints ->
        val room = space.roundToPx()
        val inside = constraints.offset(-2 * room, -2 * room)
        val placeables = measurables.map { it.measure(inside) }
        val width = inside.constrainWidth(placeables.maxOfOrNull { it.width } ?: 0)
        val height = inside.constrainHeight(placeables.maxOfOrNull { it.height } ?: 0)
        layout(width + 2 * room, height + 2 * room) { placeables.forEach { it.place(room, room) } }
    }
}

/** Takes up only what [ShadowRoom] holds, not the room around it. Goes outside the fading layer. */
internal fun Modifier.withoutShadowRoom(space: Dp): Modifier =
    layout { measurable, constraints ->
        val room = space.roundToPx()

        fun Int.withRoom() = if (this == 0 || this == Constraints.Infinity) this else this + 2 * room
        val placeable =
            measurable.measure(
                Constraints(
                    minWidth = constraints.minWidth.withRoom(),
                    maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + 2 * room else Constraints.Infinity,
                    minHeight = constraints.minHeight.withRoom(),
                    maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + 2 * room else Constraints.Infinity,
                ),
            )
        val width = constraints.constrainWidth((placeable.width - 2 * room).coerceAtLeast(0))
        val height = constraints.constrainHeight((placeable.height - 2 * room).coerceAtLeast(0))
        layout(width, height) { placeable.place(-room, -room) }
    }
