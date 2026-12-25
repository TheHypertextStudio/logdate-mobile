@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui.arrange

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.logdate.feature.library.ui.LibraryPhotoSize
import app.logdate.ui.common.DropdownMenu
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.platform.PlatformIcons
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.library_kind
import logdate.client.feature.library.generated.resources.library_kind_all
import logdate.client.feature.library.generated.resources.library_kind_handwriting
import logdate.client.feature.library.generated.resources.library_kind_photos
import logdate.client.feature.library.generated.resources.library_kind_recordings
import logdate.client.feature.library.generated.resources.library_kind_stickers
import logdate.client.feature.library.generated.resources.library_kind_videos
import logdate.client.feature.library.generated.resources.library_order
import logdate.client.feature.library.generated.resources.library_order_date
import logdate.client.feature.library.generated.resources.library_order_place
import logdate.client.feature.library.generated.resources.library_photos_large
import logdate.client.feature.library.generated.resources.library_photos_medium
import logdate.client.feature.library.generated.resources.library_photos_small
import logdate.client.feature.library.generated.resources.library_postcards
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * What the Library's menus offer and what is chosen in them.
 *
 * @property orders The orders to choose from. By place is left out while nothing has a place.
 * @property isArranging Whether [order] was just chosen and the grid is still getting there.
 * @property kinds The kinds in the Library. With only one there is nothing to choose.
 * @property kind The only kind on show, or null for everything.
 */
@Immutable
data class LibraryMenuState(
    val order: LibraryOrder = LibraryOrder.Date,
    val orders: List<LibraryOrder> = listOf(LibraryOrder.Date),
    val isArranging: Boolean = false,
    val kind: LibraryKind? = null,
    val kinds: List<LibraryKind> = emptyList(),
)

/** What the Library is ordered by and how big its photos are. */
@Composable
internal fun LibraryOrderMenu(
    state: LibraryMenuState,
    photoSize: LibraryPhotoSize,
    onOrderChange: (LibraryOrder) -> Unit,
    onPhotoSizeChange: (LibraryPhotoSize) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    MenuChip(
        name = stringResource(Res.string.library_order),
        choice = stringResource(state.order.label),
        isHighlighted = state.order != LibraryOrder.Date,
        isWorking = state.isArranging,
        enabled = enabled,
        modifier = modifier.testTag(LibraryMenuTags.ORDER),
    ) { choose ->
        Presence(visible = state.orders.size > 1) {
            Column {
                state.orders.forEach { order -> MenuChoice(order.label, order == state.order) { choose { onOrderChange(order) } } }
                HorizontalDivider()
            }
        }
        LibraryPhotoSize.entries.reversed().forEach { size ->
            MenuChoice(size.label, size == photoSize) { choose { onPhotoSizeChange(size) } }
        }
    }
}

/** Which kind of thing the Library shows. */
@Composable
internal fun LibraryKindMenu(
    state: LibraryMenuState,
    onKindChange: (LibraryKind?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    MenuChip(
        name = stringResource(Res.string.library_kind),
        choice = stringResource(state.kind.label),
        isHighlighted = state.kind != null,
        isWorking = false,
        enabled = enabled,
        modifier = modifier.testTag(LibraryMenuTags.KIND),
    ) { choose ->
        (listOf(null) + state.kinds).forEach { kind -> MenuChoice(kind.label, kind == state.kind) { choose { onKindChange(kind) } } }
    }
}

/**
 * A chip that says what is chosen and opens a menu to choose something else.
 *
 * @param name What the choice is about, for screen readers.
 * @param isHighlighted Whether the choice is not the usual one, so it is not forgotten.
 * @param items The menu. Each item passes what it does to the function it is given, which closes the menu first.
 */
@Composable
private fun MenuChip(
    name: String,
    choice: String,
    isHighlighted: Boolean,
    isWorking: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    items: @Composable (choose: (() -> Unit) -> Unit) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = isHighlighted,
            onClick = { isOpen = true },
            enabled = enabled,
            label = { Text(choice) },
            trailingIcon = {
                ContentSwap(targetState = isWorking, label = "MenuChipIcon") { working ->
                    if (working) {
                        CircularProgressIndicator(
                            Modifier.size(18.dp).loadingDescription(),
                            color = LocalContentColor.current,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(PlatformIcons.expandMore(), contentDescription = null, Modifier.size(18.dp))
                    }
                }
            },
            modifier =
                modifier.semantics {
                    contentDescription = name
                    stateDescription = choice
                    role = Role.DropdownList
                },
        )
        DropdownMenu(isOpen, { isOpen = false }) {
            items { choice ->
                isOpen = false
                choice()
            }
        }
    }
}

@Composable
private fun MenuChoice(
    label: StringResource,
    isChosen: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        onClick = onClick,
        trailingIcon = if (isChosen) ({ Icon(PlatformIcons.check(), contentDescription = null) }) else null,
        modifier =
            Modifier.semantics {
                role = Role.RadioButton
                selected = isChosen
            },
    )
}

private val LibraryOrder.label: StringResource
    get() =
        when (this) {
            LibraryOrder.Date -> Res.string.library_order_date
            LibraryOrder.Place -> Res.string.library_order_place
        }

private val LibraryPhotoSize.label: StringResource
    get() =
        when (this) {
            LibraryPhotoSize.Small -> Res.string.library_photos_small
            LibraryPhotoSize.Medium -> Res.string.library_photos_medium
            LibraryPhotoSize.Large -> Res.string.library_photos_large
        }

private val LibraryKind?.label: StringResource
    get() =
        when (this) {
            null -> Res.string.library_kind_all
            LibraryKind.Photo -> Res.string.library_kind_photos
            LibraryKind.Video -> Res.string.library_kind_videos
            LibraryKind.Recording -> Res.string.library_kind_recordings
            LibraryKind.Handwriting -> Res.string.library_kind_handwriting
            LibraryKind.Canvas -> Res.string.library_postcards
            LibraryKind.Sticker -> Res.string.library_kind_stickers
        }

object LibraryMenuTags {
    const val ORDER = "library_order_menu"
    const val KIND = "library_kind_menu"
}
