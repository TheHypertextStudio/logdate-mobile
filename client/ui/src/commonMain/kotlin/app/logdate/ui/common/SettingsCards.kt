@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.readableInkOn

/** Shaped tonal badge for leading icons inside expandable toggles and hero cards. */
@Composable
fun SettingsIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    shape: Shape = MaterialShapes.Cookie4Sided.toShape(),
) {
    Box(
        modifier = modifier.size(SettingsDefaults.IconBadgeSize).clip(shape).background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(SettingsDefaults.IconBadgeGlyphSize),
        )
    }
}

/** Expressive avatar displaying an entity's initial or optional [imageContent]. */
@Composable
fun SettingsEntityAvatar(
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = SettingsDefaults.EntityAvatarSize,
    containerColor: Color = MaterialTheme.colorScheme.tertiaryContainer,
    contentColor: Color =
        if (containerColor == MaterialTheme.colorScheme.tertiaryContainer) {
            MaterialTheme.colorScheme.onTertiaryContainer
        } else {
            readableInkOn(containerColor)
        },
    shape: Shape = MaterialShapes.Cookie9Sided.toShape(),
    imageContent: (@Composable () -> Unit)? = null,
) {
    Box(
        modifier = modifier.size(size).clip(shape).background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        ContentSwap(
            targetState = imageContent,
            contentAlignment = Alignment.Center,
            label = "settingsEntityAvatar",
        ) { shownImage ->
            if (shownImage != null) {
                shownImage()
            } else {
                Text(
                    text = label.take(1).uppercase(),
                    style = if (size >= 64.dp) MaterialTheme.typography.displaySmallEmphasized else MaterialTheme.typography.titleLarge,
                    color = contentColor,
                )
            }
        }
    }
}

/** Unboxed icon-led explanatory fact placed directly on the page canvas. */
@Composable
fun SettingsFactRow(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = if (title != null) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(SettingsDefaults.IconSize),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs),
        ) {
            Presence(value = title) { shownTitle ->
                Text(
                    text = shownTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Cohesive read-only card for facts, summaries, and disclosures without row semantics. */
@Composable
fun SettingsSummaryCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable ColumnScope.() -> Unit,
) {
    MaterialCard(
        modifier = modifier,
        title = title,
        containerColor = containerColor,
        contentColor = contentColor,
        contentPadding = SettingsDefaults.CardPadding,
        content = content,
    )
}

/** Extra-large tonal hero card for primary account, backup, sync, and feature states. */
@Composable
fun SettingsHeroCard(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    badge: (@Composable () -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    actions: (@Composable () -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
) {
    MaterialCard(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = containerColor,
        contentColor = contentColor,
        contentPadding = SettingsDefaults.CardPadding,
    ) {
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = PresenceArrangement.spacedBy(Spacing.md),
            ) {
                Presence(value = badge) { shownBadge -> shownBadge() }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = contentColor,
                    modifier = Modifier.weight(1f).headingText(),
                )
            }
            Presence(value = description) { shownDescription ->
                Text(
                    text = shownDescription,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                )
            }
            Presence(value = content) { shownContent -> shownContent() }
            Presence(value = actions) { shownActions ->
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    shownActions()
                }
            }
        }
    }
}

/** Tonal toggle card whose whole header switches a feature and animates [extra] while enabled. */
@Composable
fun ExpandableToggleSettingsCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    extra: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val reduceMotion by rememberSystemReduceMotion()
    val containerColor by animateColorAsState(
        targetValue = if (checked) scheme.secondaryContainer else scheme.surfaceContainer,
        animationSpec = if (reduceMotion) snap() else motion.fastEffectsSpec(),
        label = "expandableToggleCardContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = if (checked) scheme.onSecondaryContainer else scheme.onSurface,
        animationSpec = if (reduceMotion) snap() else motion.fastEffectsSpec(),
        label = "expandableToggleCardContent",
    )
    val badgeContainer by animateColorAsState(
        targetValue = if (checked) scheme.primary else scheme.secondaryContainer,
        animationSpec = if (reduceMotion) snap() else motion.fastEffectsSpec(),
        label = "expandableToggleBadgeContainer",
    )
    val badgeContent by animateColorAsState(
        targetValue = if (checked) scheme.onPrimary else scheme.onSecondaryContainer,
        animationSpec = if (reduceMotion) snap() else motion.fastEffectsSpec(),
        label = "expandableToggleBadgeContent",
    )
    val subtitleColor = if (checked) scheme.onSecondaryContainer else scheme.onSurfaceVariant

    Surface(
        modifier = modifier.fillMaxWidth().disabledAlpha(enabled),
        shape = MaterialTheme.shapes.extraLarge,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column(modifier = Modifier.padding(SettingsDefaults.CardPadding)) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = SettingsDefaults.MinimumTouchTarget)
                        .clip(MaterialTheme.shapes.large)
                        .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                SettingsIconBadge(
                    icon = icon,
                    containerColor = badgeContainer,
                    contentColor = badgeContent,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = contentColor)
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = subtitleColor)
                }
                SettingsSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
            }
            Presence(value = extra?.takeIf { checked }) { shownExtra ->
                Column(modifier = Modifier.padding(top = Spacing.sm)) {
                    shownExtra()
                }
            }
        }
    }
}
