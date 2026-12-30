@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui.labs

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.datastore.LogdatePreferencesDataSource
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.feature.core.activity.PhoneActivityLink
import app.logdate.feature.core.activity.PhoneActivityLinkState
import app.logdate.feature.core.activity.busy
import app.logdate.feature.core.activity.detail
import app.logdate.feature.core.activity.rememberPhoneActivityLink
import app.logdate.feature.core.settings.ui.PlacesBetaSettingsItem
import app.logdate.feature.core.settings.ui.PlacesBetaSettingsViewModel
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.common.ToggleSettingsItem
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.labs_activity_awareness_description
import logdate.client.feature.core.generated.resources.labs_activity_awareness_title
import logdate.client.feature.core.generated.resources.labs_empty
import logdate.client.feature.core.generated.resources.labs_intro
import logdate.client.feature.core.generated.resources.labs_section_unreleased
import logdate.client.feature.core.generated.resources.labs_settings_title
import logdate.client.feature.core.generated.resources.phone_activity_link
import logdate.client.feature.core.generated.resources.phone_activity_open_settings
import logdate.client.feature.core.generated.resources.phone_activity_unlink
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * Labs: switches for features that have not launched, for testing them in a release build.
 */
@Composable
fun LabsSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LabsSettingsViewModel = koinViewModel(),
    placesBetaViewModel: PlacesBetaSettingsViewModel = koinViewModel(),
    preferences: LogdatePreferencesDataSource = koinInject(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val placesBetaState by placesBetaViewModel.state.collectAsStateWithLifecycle()
    val developerMode by remember(preferences) { preferences.observeDeveloperModeEnabled() }.collectAsStateWithLifecycle(false)

    LabsSettingsContent(
        uiState = uiState,
        developerModeEnabled = developerMode,
        betaSettingsContent = { PlacesBetaSettingsItem(placesBetaState, placesBetaViewModel::setEnabled) },
        onBack = onBack,
        onSetEnabled = viewModel::setEnabled,
        activityLink = rememberPhoneActivityLink(),
        modifier = modifier,
    )
}

@Composable
fun LabsSettingsContent(
    uiState: LabsUiState,
    onBack: () -> Unit,
    onSetEnabled: (FeatureFlag, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    activityLink: PhoneActivityLink = PhoneActivityLink(PhoneActivityLinkState.Unavailable),
    developerModeEnabled: Boolean = false,
    betaSettingsContent: (@Composable () -> Unit)? = null,
) {
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)
    SettingsScaffold(
        title = stringResource(Res.string.labs_settings_title),
        onBack = onBack,
        modifier = modifier,
        secondaryContent = {
            item {
                LabsFlagsSection(
                    uiState = uiState,
                    developerModeEnabled = developerModeEnabled,
                    betaSettingsContent = betaSettingsContent,
                    onSetEnabled = onSetEnabled,
                    activityLink = activityLink,
                    modifier = edgePadding,
                )
            }
        },
    ) {
        item {
            Text(
                text = stringResource(Res.string.labs_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = edgePadding,
            )
        }
    }
}

@Composable
private fun LabsFlagsSection(
    uiState: LabsUiState,
    onSetEnabled: (FeatureFlag, Boolean) -> Unit,
    activityLink: PhoneActivityLink,
    developerModeEnabled: Boolean,
    betaSettingsContent: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val flags = if (developerModeEnabled) (uiState as? LabsUiState.Ready)?.flags.orEmpty() else emptyList()
    if (betaSettingsContent == null && uiState !is LabsUiState.Ready) return
    ContentSwap(targetState = betaSettingsContent == null && flags.isEmpty()) { empty ->
        if (empty) {
            Text(
                text = stringResource(Res.string.labs_empty),
                style = MaterialTheme.typography.bodyMedium,
                modifier = modifier,
            )
        } else {
            SettingsSection(
                title = stringResource(Res.string.labs_section_unreleased),
                modifier = modifier,
            ) {
                betaSettingsContent?.invoke()
                flags.forEach { row ->
                    // Activity awareness has its own rows; every row stays a direct child of the section.
                    val isActivityAwareness = row.flag == FeatureFlag.ACTIVITY_AWARENESS
                    PhoneActivitySettingsRows(activityLink, shown = isActivityAwareness)
                    Presence(value = row.flag.labsCopy()?.takeUnless { isActivityAwareness }) { copy ->
                        ToggleSettingsItem(
                            title = stringResource(copy.title),
                            description = stringResource(copy.description),
                            checked = row.enabled,
                            onCheckedChange = { enabled -> onSetEnabled(row.flag, enabled) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneActivitySettingsRows(
    link: PhoneActivityLink,
    shown: Boolean,
) {
    val unlink = link.state == PhoneActivityLinkState.Linked || link.state == PhoneActivityLinkState.UnlinkWriteFailed
    val (title, action) =
        when {
            unlink -> Res.string.phone_activity_unlink to link.onUnlink
            link.state == PhoneActivityLinkState.Denied -> Res.string.phone_activity_open_settings to link.onOpenSettings
            link.state == PhoneActivityLinkState.Unavailable -> Res.string.labs_activity_awareness_title to null
            else -> Res.string.phone_activity_link to link.onLink
        }
    Presence(visible = shown) {
        ContentSwap(targetState = action, contentKey = { it == null }) { shownAction ->
            if (shownAction == null) {
                SettingsFactRow(
                    icon = Icons.Rounded.Info,
                    title = stringResource(title),
                    text = stringResource(link.state.detail() ?: Res.string.labs_activity_awareness_description),
                    modifier = Modifier.padding(SettingsDefaults.CardPadding),
                )
            } else {
                SimpleSettingsItem(
                    title = stringResource(title),
                    description = stringResource(link.state.detail() ?: Res.string.labs_activity_awareness_description),
                    enabled = !link.state.busy,
                    onClick = shownAction,
                    action = {},
                )
            }
        }
    }
    Presence(visible = shown && link.optedIn && !unlink && !link.state.busy) {
        SimpleSettingsItem(
            title = stringResource(Res.string.phone_activity_unlink),
            description = null,
            onClick = link.onUnlink,
            action = {},
        )
    }
}
