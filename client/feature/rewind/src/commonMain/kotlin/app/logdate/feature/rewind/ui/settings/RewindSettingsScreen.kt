@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import app.logdate.client.intelligence.curation.CurationConfig
import app.logdate.ui.common.MasterFeatureToggle
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsFeatureGroup
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSubsection
import app.logdate.ui.common.ToggleSettingsItem
import app.logdate.ui.theme.Spacing
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.rewind_settings_auto_generation_helper
import logdate.client.feature.rewind.generated.resources.rewind_settings_auto_generation_label
import logdate.client.feature.rewind.generated.resources.rewind_settings_include_screenshots_helper
import logdate.client.feature.rewind.generated.resources.rewind_settings_include_screenshots_label
import logdate.client.feature.rewind.generated.resources.rewind_settings_notifications_helper
import logdate.client.feature.rewind.generated.resources.rewind_settings_notifications_label
import logdate.client.feature.rewind.generated.resources.rewind_settings_replies_helper
import logdate.client.feature.rewind.generated.resources.rewind_settings_replies_label
import logdate.client.feature.rewind.generated.resources.rewind_settings_strictness_helper
import logdate.client.feature.rewind.generated.resources.rewind_settings_strictness_label
import logdate.client.feature.rewind.generated.resources.rewind_settings_strictness_lenient
import logdate.client.feature.rewind.generated.resources.rewind_settings_strictness_standard
import logdate.client.feature.rewind.generated.resources.rewind_settings_strictness_strict
import logdate.client.feature.rewind.generated.resources.rewind_settings_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Settings screen for the Rewind feature. Lets the user opt out of automatic
 * weekly generation and the "Rewind ready" notification, choose how aggressively
 * borderline photos get filtered, and decide whether screenshots can appear.
 */
@Composable
fun RewindSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RewindSettingsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    RewindSettingsContent(
        autoGenerationEnabled = uiState.autoGenerationEnabled,
        notificationsEnabled = uiState.notificationsEnabled,
        reflectionRepliesEnabled = uiState.reflectionRepliesEnabled,
        curationStrictness = uiState.curationStrictness,
        includeScreenshots = uiState.includeScreenshots,
        onAutoGenerationToggled = viewModel::setAutoGenerationEnabled,
        onNotificationsToggled = viewModel::setNotificationsEnabled,
        onReflectionRepliesToggled = viewModel::setReflectionRepliesEnabled,
        onCurationStrictnessChanged = viewModel::setCurationStrictness,
        onIncludeScreenshotsToggled = viewModel::setIncludeScreenshots,
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
fun RewindSettingsContent(
    autoGenerationEnabled: Boolean,
    notificationsEnabled: Boolean,
    reflectionRepliesEnabled: Boolean,
    onAutoGenerationToggled: (Boolean) -> Unit,
    onNotificationsToggled: (Boolean) -> Unit,
    onReflectionRepliesToggled: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    curationStrictness: CurationConfig.Strictness = CurationConfig.Strictness.STANDARD,
    includeScreenshots: Boolean = false,
    onCurationStrictnessChanged: (CurationConfig.Strictness) -> Unit = {},
    onIncludeScreenshotsToggled: (Boolean) -> Unit = {},
) {
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)
    SettingsScaffold(
        title = stringResource(Res.string.rewind_settings_title),
        onBack = onBack,
        modifier = modifier,
        secondaryContent = {
            item {
                RewindCurationSection(
                    curationStrictness = curationStrictness,
                    includeScreenshots = includeScreenshots,
                    onCurationStrictnessChanged = onCurationStrictnessChanged,
                    onIncludeScreenshotsToggled = onIncludeScreenshotsToggled,
                    enabled = autoGenerationEnabled,
                    modifier = edgePadding,
                )
            }
        },
    ) {
        item {
            RewindDescription(modifier = edgePadding)
        }

        item {
            RewindGenerationSection(
                autoGenerationEnabled = autoGenerationEnabled,
                notificationsEnabled = notificationsEnabled,
                reflectionRepliesEnabled = reflectionRepliesEnabled,
                onAutoGenerationToggled = onAutoGenerationToggled,
                onNotificationsToggled = onNotificationsToggled,
                onReflectionRepliesToggled = onReflectionRepliesToggled,
                modifier = edgePadding,
            )
        }
    }
}

@Composable
private fun RewindDescription(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(Res.string.rewind_settings_auto_generation_helper),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
private fun RewindGenerationSection(
    autoGenerationEnabled: Boolean,
    notificationsEnabled: Boolean,
    reflectionRepliesEnabled: Boolean,
    onAutoGenerationToggled: (Boolean) -> Unit,
    onNotificationsToggled: (Boolean) -> Unit,
    onReflectionRepliesToggled: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        MasterFeatureToggle(
            label = stringResource(Res.string.rewind_settings_auto_generation_label),
            checked = autoGenerationEnabled,
            onCheckedChange = onAutoGenerationToggled,
        )

        SettingsFeatureGroup(enabled = autoGenerationEnabled) {
            MaterialContainer {
                ToggleSettingsItem(
                    title = stringResource(Res.string.rewind_settings_notifications_label),
                    description = stringResource(Res.string.rewind_settings_notifications_helper),
                    checked = notificationsEnabled,
                    onCheckedChange = onNotificationsToggled,
                )
                ToggleSettingsItem(
                    title = stringResource(Res.string.rewind_settings_replies_label),
                    description = stringResource(Res.string.rewind_settings_replies_helper),
                    checked = reflectionRepliesEnabled,
                    onCheckedChange = onReflectionRepliesToggled,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RewindCurationSection(
    curationStrictness: CurationConfig.Strictness,
    includeScreenshots: Boolean,
    onCurationStrictnessChanged: (CurationConfig.Strictness) -> Unit,
    onIncludeScreenshotsToggled: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    SettingsFeatureGroup(enabled = enabled) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            SettingsSubsection(
                title = stringResource(Res.string.rewind_settings_strictness_label),
                description = stringResource(Res.string.rewind_settings_strictness_helper),
            ) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val options =
                        listOf(
                            CurationConfig.Strictness.LENIENT to Res.string.rewind_settings_strictness_lenient,
                            CurationConfig.Strictness.STANDARD to Res.string.rewind_settings_strictness_standard,
                            CurationConfig.Strictness.STRICT to Res.string.rewind_settings_strictness_strict,
                        )
                    options.forEachIndexed { index, (value, label) ->
                        SegmentedButton(
                            selected = curationStrictness == value,
                            onClick = { onCurationStrictnessChanged(value) },
                            enabled = enabled,
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                        ) {
                            Text(stringResource(label))
                        }
                    }
                }
            }

            MaterialContainer {
                ToggleSettingsItem(
                    title = stringResource(Res.string.rewind_settings_include_screenshots_label),
                    description = stringResource(Res.string.rewind_settings_include_screenshots_helper),
                    checked = includeScreenshots,
                    onCheckedChange = onIncludeScreenshotsToggled,
                )
            }
        }
    }
}
