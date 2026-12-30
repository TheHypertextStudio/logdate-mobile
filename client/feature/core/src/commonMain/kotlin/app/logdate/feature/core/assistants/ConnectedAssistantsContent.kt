@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.assistants

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import app.logdate.client.repository.assistants.AssistantCapability
import app.logdate.ui.common.ExpandableToggleSettingsCard
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsEntityAvatar
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsHeroCard
import app.logdate.ui.common.SettingsIconBadge
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSubsection
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.buttonRole
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.android_assistants_title
import logdate.client.feature.core.generated.resources.assistant_can_see_and_do
import logdate.client.feature.core.generated.resources.assistant_connected_on
import logdate.client.feature.core.generated.resources.assistant_disconnect
import logdate.client.feature.core.generated.resources.assistant_disconnect_note
import logdate.client.feature.core.generated.resources.assistant_disconnecting
import logdate.client.feature.core.generated.resources.assistant_no_activity
import logdate.client.feature.core.generated.resources.assistant_recent_activity
import logdate.client.feature.core.generated.resources.assistants_anytime_description
import logdate.client.feature.core.generated.resources.assistants_anytime_explanation
import logdate.client.feature.core.generated.resources.assistants_anytime_how
import logdate.client.feature.core.generated.resources.assistants_anytime_title
import logdate.client.feature.core.generated.resources.assistants_anytime_updating
import logdate.client.feature.core.generated.resources.assistants_connected
import logdate.client.feature.core.generated.resources.assistants_copy_link
import logdate.client.feature.core.generated.resources.assistants_device_only
import logdate.client.feature.core.generated.resources.assistants_hero_body
import logdate.client.feature.core.generated.resources.assistants_hero_hint
import logdate.client.feature.core.generated.resources.assistants_hero_title
import logdate.client.feature.core.generated.resources.assistants_not_used
import logdate.client.feature.core.generated.resources.assistants_on_this_phone
import logdate.client.feature.core.generated.resources.assistants_title
import logdate.client.feature.core.generated.resources.assistants_used
import org.jetbrains.compose.resources.stringResource

/**
 * Settings › Assistants. [anytimeAccess] is null when the protected gateway isn't available, so its switch
 * never appears for something that can't work. [anytimeFailure] is the caller's specific reason the last
 * change to anytime access did not take effect. [androidAssistants] is what assistants on this phone may
 * see and do, or null where Android assistants aren't available.
 */
@Composable
fun ConnectedAssistantsContent(
    assistants: List<ConnectedAssistantSummary>,
    deviceName: String,
    anytimeAccess: Boolean?,
    onOpenAssistant: (String) -> Unit,
    onCopyConnectorLink: () -> Unit,
    onAnytimeAccessChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    anytimeChanging: Boolean = false,
    anytimeFailure: String? = null,
    androidAssistants: Set<AssistantCapability>? = null,
    onOpenAndroidAssistants: () -> Unit = {},
) {
    SettingsScaffold(
        title = stringResource(Res.string.assistants_title),
        onBack = onBack,
    ) {
        if (assistants.isEmpty()) {
            item(key = "hero") {
                AssistantsHero(onCopyConnectorLink, Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding))
            }
        } else {
            item(key = "connected") {
                SettingsSubsection(
                    title = stringResource(Res.string.assistants_connected),
                    modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        assistants.forEach { assistant ->
                            ConnectedAssistantCard(assistant, onClick = { onOpenAssistant(assistant.id) })
                        }
                    }
                }
            }
        }
        androidAssistants?.let { allowed ->
            item(key = "android") {
                SettingsSubsection(
                    title = stringResource(Res.string.assistants_on_this_phone),
                    modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                ) {
                    AndroidAssistantsCard(allowed, onOpenAndroidAssistants)
                }
            }
        }
        item(key = "availability") {
            AssistantsAvailability(
                deviceName = deviceName,
                anytimeAccess = anytimeAccess,
                changing = anytimeChanging,
                failure = anytimeFailure,
                onAnytimeAccessChange = onAnytimeAccessChange,
                modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
            )
        }
        if (assistants.isNotEmpty()) {
            item(key = "hero") {
                AssistantsHero(onCopyConnectorLink, Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding))
            }
        }
    }
}

@Composable
private fun AssistantsHero(
    onCopyConnectorLink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsHeroCard(
        title = stringResource(Res.string.assistants_hero_title),
        description = stringResource(Res.string.assistants_hero_body),
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        actions = {
            Button(
                onClick = onCopyConnectorLink,
                contentPadding = ButtonDefaults.MediumContentPadding,
                modifier = Modifier.heightIn(min = ButtonDefaults.MediumContainerHeight),
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                Text(
                    stringResource(Res.string.assistants_copy_link),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = ButtonDefaults.MediumIconSpacing),
                )
            }
        },
        content = {
            Text(
                stringResource(Res.string.assistants_hero_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        },
    )
}

@Composable
private fun ConnectedAssistantCard(
    assistant: ConnectedAssistantSummary,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.buttonRole(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(SettingsDefaults.CardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            SettingsEntityAvatar(label = assistant.name)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(assistant.name, style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    AssistantCapabilityIcons(assistant.capabilities)
                    Text(
                        assistant.lastUsedLabel?.let { stringResource(Res.string.assistants_used, it) }
                            ?: stringResource(Res.string.assistants_not_used),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AndroidAssistantsCard(
    allowed: Set<AssistantCapability>,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.buttonRole(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(SettingsDefaults.CardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            SettingsIconBadge(icon = Icons.Rounded.PhoneAndroid)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    stringResource(Res.string.android_assistants_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    androidAssistantsSummary(allowed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AssistantsAvailability(
    deviceName: String,
    anytimeAccess: Boolean?,
    changing: Boolean,
    failure: String?,
    onAnytimeAccessChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    ContentSwap(
        targetState = anytimeAccess,
        modifier = modifier,
        contentKey = { it == null },
        label = "AssistantsAvailability",
    ) { access ->
        if (access == null) {
            SettingsFactRow(
                icon = Icons.Rounded.Laptop,
                text = stringResource(Res.string.assistants_device_only, deviceName),
                modifier = Modifier.padding(horizontal = Spacing.xs),
            )
        } else {
            var explained by rememberSaveable { mutableStateOf(false) }
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs)) {
                ExpandableToggleSettingsCard(
                    icon = Icons.Rounded.Bedtime,
                    title = stringResource(Res.string.assistants_anytime_title, deviceName),
                    subtitle =
                        stringResource(
                            if (changing) Res.string.assistants_anytime_updating else Res.string.assistants_anytime_description,
                        ),
                    checked = access,
                    enabled = !changing,
                    onCheckedChange = onAnytimeAccessChange,
                )
                Presence(value = failure?.takeIf { !changing }) { shown ->
                    Text(
                        shown,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = Spacing.xs),
                    )
                }
                TextButton(onClick = { explained = !explained }) { Text(stringResource(Res.string.assistants_anytime_how)) }
                Presence(visible = explained) {
                    Text(
                        stringResource(Res.string.assistants_anytime_explanation),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.xs),
                    )
                }
            }
        }
    }
}

/**
 * One connected assistant: what it has done recently, what it can see and do, and the way to disconnect.
 * [offered] is what the assistant originally asked for; access can be narrowed or widened within it.
 * [failure] is the caller's specific reason the last change or disconnect did not complete.
 */
@Composable
fun ConnectedAssistantContent(
    assistant: ConnectedAssistantSummary,
    offered: Set<AssistantCapability>,
    journals: List<AssistantJournalOption>,
    access: AssistantAccessSelection,
    activity: List<AssistantActivity>,
    disconnecting: Boolean,
    onAccessChange: (AssistantAccessSelection) -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit,
    failure: String? = null,
) {
    SettingsScaffold(
        title = assistant.name,
        onBack = onBack,
        compactHeader = true,
    ) {
        item(key = "header") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                SettingsEntityAvatar(label = assistant.name, size = SettingsDefaults.HeroAvatarSize)
                Text(
                    listOfNotNull(
                        stringResource(Res.string.assistant_connected_on, assistant.connectedLabel),
                        assistant.lastUsedLabel?.let { stringResource(Res.string.assistants_used, it) },
                    ).joinToString("\u2003"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        item(key = "activity") {
            SettingsSubsection(
                title = stringResource(Res.string.assistant_recent_activity),
                modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
            ) {
                ContentSwap(targetState = activity.isEmpty(), label = "assistantActivityEmpty") { isEmpty ->
                    if (isEmpty) {
                        Text(
                            stringResource(Res.string.assistant_no_activity),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = Spacing.xs),
                        )
                    } else {
                        SettingsSummaryCard {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                activity.forEach { entry -> AssistantActivityRow(entry) }
                            }
                        }
                    }
                }
            }
        }
        item(key = "access-label") {
            Text(
                text = stringResource(Res.string.assistant_can_see_and_do),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier =
                    Modifier
                        .headingText()
                        .padding(horizontal = SettingsDefaults.ContentHorizontalPadding + Spacing.xs),
            )
        }
        assistantAccessTiles(
            offered = offered,
            journals = journals,
            selection = access,
            enabled = !disconnecting,
            onSelectionChange = onAccessChange,
            showGroupLabels = false,
            itemHorizontalPadding = SettingsDefaults.ContentHorizontalPadding,
        )
        item(key = "disconnect") {
            Column(
                Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
            ) {
                Presence(value = failure?.takeIf { !disconnecting }) { shown ->
                    Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
                FilledTonalButton(
                    onClick = onDisconnect,
                    enabled = !disconnecting,
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    contentPadding = ButtonDefaults.MediumContentPadding,
                    modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
                ) {
                    Text(
                        stringResource(if (disconnecting) Res.string.assistant_disconnecting else Res.string.assistant_disconnect),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Text(
                    stringResource(Res.string.assistant_disconnect_note, assistant.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun AssistantActivityRow(entry: AssistantActivity) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        SettingsIconBadge(
            icon = entry.capability.icon,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        Column(Modifier.weight(1f)) {
            Text(entry.description, style = MaterialTheme.typography.bodyLarge)
            Text(entry.timeLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
