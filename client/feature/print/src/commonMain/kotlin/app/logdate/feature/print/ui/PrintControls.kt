@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.feature.print.order.Price
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_preview
import logdate.client.feature.print.generated.resources.print_price
import logdate.client.feature.print.generated.resources.print_total
import org.jetbrains.compose.resources.stringResource

/** The one thing to do next. With [onPreview], a button beside it shows the printed thing by itself. */
@Composable
internal fun MainAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isBusy: Boolean = false,
    onPreview: (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Presence(value = onPreview, axis = PresenceAxis.Horizontal) { openPreview ->
            FilledTonalIconButton(
                onClick = openPreview,
                shapes = IconButtonDefaults.shapes(),
                colors =
                    IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                modifier = Modifier.size(width = PreviewWidth, height = ActionHeight),
            ) { Icon(Icons.Outlined.Visibility, stringResource(Res.string.print_preview)) }
        }
        Button(
            onClick = onClick,
            enabled = enabled,
            shapes = ButtonDefaults.shapesFor(ActionHeight),
            modifier = Modifier.weight(1f).heightIn(min = ActionHeight),
        ) {
            Presence(visible = isBusy, axis = PresenceAxis.Horizontal) {
                LoadingIndicator(Modifier.padding(end = Spacing.sm).size(28.dp), color = LocalContentColor.current)
            }
            Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
    }
}

/** A choice beside or above the main one, without a background. */
@Composable
internal fun QuietAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.heightIn(min = SmallActionHeight),
    ) { ActionLabel(label, icon) }
}

/** A choice that belongs to the content rather than to the screen, such as adding an address. */
@Composable
internal fun TonalAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        colors =
            ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        modifier = modifier.heightIn(min = SmallActionHeight),
    ) { ActionLabel(label, icon) }
}

@Composable
private fun ActionLabel(
    label: String,
    icon: ImageVector?,
) {
    Presence(value = icon, axis = PresenceAxis.Horizontal) {
        Icon(it, contentDescription = null, Modifier.padding(end = Spacing.sm).size(20.dp))
    }
    Text(label, textAlign = TextAlign.Center)
}

/** One choice out of a few, as joined buttons. The chosen one becomes round. */
@Composable
internal fun <T> JoinedChoice(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            val start = if (index == 0) 24.dp else 8.dp
            val end = if (index == options.lastIndex) 24.dp else 8.dp
            ToggleButton(
                checked = isSelected,
                onCheckedChange = { onSelect(option) },
                shapes =
                    ToggleButtonShapes(
                        shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
                        pressedShape = ToggleButtonDefaults.pressedShape,
                        checkedShape = CircleShape,
                    ),
                modifier =
                    Modifier.weight(1f).heightIn(min = SmallActionHeight).semantics {
                        role = Role.RadioButton
                        this.selected = isSelected
                    },
                contentPadding = PaddingValues(horizontal = Spacing.sm),
            ) {
                // Large text goes onto a second line between words, and shrinks rather than being cut off.
                Text(
                    label(option),
                    maxLines = if (" " in label(option)) 2 else 1,
                    textAlign = TextAlign.Center,
                    autoSize = TextAutoSize.StepBased(MinChoiceText, LocalTextStyle.current.fontSize),
                )
            }
        }
    }
}

/** The outline of row [index] of [count] in a joined list. The chosen row is round on every side. */
internal fun joinedRowShape(
    index: Int,
    count: Int,
    isSelected: Boolean = false,
): Shape {
    val top = if (index == 0 || isSelected) OuterCorner else InnerCorner
    val bottom = if (index == count - 1 || isSelected) OuterCorner else InnerCorner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
internal fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier = modifier.headingText(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** What a screen is about, with a line under it. */
@Composable
internal fun Headline(
    title: String,
    detail: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs)) {
        Text(
            title,
            modifier = Modifier.headingText(),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Presence(value = detail) { Hint(it, style = MaterialTheme.typography.bodyLarge) }
    }
}

@Composable
internal fun Hint(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    Text(text, modifier, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Something that needs an answer or another try, read out as soon as it appears. */
@Composable
internal fun NoticeCard(
    icon: ImageVector,
    title: String,
    detail: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = RoundedCornerShape(OuterCorner),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Icon(icon, contentDescription = null, Modifier.size(24.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Presence(value = detail) { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
                content()
            }
        }
    }
}

/** A name on the left and what it is on the right, read out together. */
@Composable
internal fun DetailRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.End)
    }
}

@Composable
internal fun TotalRow(
    total: Price,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
                stringResource(Res.string.print_total),
                Modifier.weight(1f).alignByBaseline(),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(Res.string.print_price, total.amount),
                Modifier.alignByBaseline(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

internal val ActionHeight = 56.dp
internal val SmallActionHeight = 48.dp
private val PreviewWidth = 64.dp
internal val OuterCorner = 24.dp
private val InnerCorner = 6.dp
private val MinChoiceText = 12.sp
