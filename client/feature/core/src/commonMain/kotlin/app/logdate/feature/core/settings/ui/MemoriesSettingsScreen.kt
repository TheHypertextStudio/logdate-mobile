@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.datastore.EntryStartMode
import app.logdate.client.domain.recommendation.RecallMode
import app.logdate.client.domain.recommendation.WidgetContentType
import app.logdate.ui.common.LinkedToggleSettingsItem
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsChoiceItem
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SettingsSubsection
import app.logdate.ui.common.ToggleSettingsItem
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.memories
import logdate.client.feature.core.generated.resources.recall_mode
import logdate.client.feature.core.generated.resources.recall_mode_on_this_day
import logdate.client.feature.core.generated.resources.recall_mode_on_this_day_description
import logdate.client.feature.core.generated.resources.recall_mode_rediscover
import logdate.client.feature.core.generated.resources.recall_mode_rediscover_description
import logdate.client.feature.core.generated.resources.recommendations
import logdate.client.feature.core.generated.resources.recommendations_privacy_note
import logdate.client.feature.core.generated.resources.recommendations_summary_off
import logdate.client.feature.core.generated.resources.recommendations_summary_on
import logdate.client.feature.core.generated.resources.widget_add_fixed_memory
import logdate.client.feature.core.generated.resources.widget_add_new_entry
import logdate.client.feature.core.generated.resources.widget_add_to_home_screen
import logdate.client.feature.core.generated.resources.widget_content_type_audio
import logdate.client.feature.core.generated.resources.widget_content_type_audio_description
import logdate.client.feature.core.generated.resources.widget_content_type_photos
import logdate.client.feature.core.generated.resources.widget_content_type_photos_description
import logdate.client.feature.core.generated.resources.widget_content_type_text
import logdate.client.feature.core.generated.resources.widget_content_type_text_description
import logdate.client.feature.core.generated.resources.widget_content_types
import logdate.client.feature.core.generated.resources.widget_settings
import logdate.client.feature.core.generated.resources.widget_setup_hint
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Overview screen for memory-related personalization settings.
 */
@Composable
fun MemoriesSettingsScreen(
    onBack: () -> Unit,
    onNavigateToRecommendations: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MemoriesSettingsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val captureModeState by viewModel.captureModeState.collectAsStateWithLifecycle()

    MemoriesSettingsContent(
        onBack = onBack,
        onNavigateToRecommendations = onNavigateToRecommendations,
        contextualRecommendationsEnabled = uiState.settings.contextualRecommendationsEnabled,
        onToggleContextualRecommendations = viewModel::toggleContextualRecommendations,
        recallMode = uiState.settings.recallMode,
        onSetRecallMode = viewModel::setRecallMode,
        widgetInstallUiState = uiState.widgetInstallUiState,
        onAddWidgetToHomeScreen = { viewModel.addWidgetToHomeScreen() },
        onAddWidgetKind = viewModel::addWidgetToHomeScreen,
        widgetContentTypes = uiState.settings.widgetContentTypes,
        onToggleContentType = viewModel::toggleWidgetContentType,
        modifier = modifier,
        captureModeState = captureModeState,
        onCaptureModeSelected = viewModel::setDefaultCaptureMode,
        saveFailed = uiState.saveFailed,
    )
}

@Composable
fun MemoriesSettingsContent(
    onBack: () -> Unit,
    onNavigateToRecommendations: () -> Unit,
    contextualRecommendationsEnabled: Boolean,
    onToggleContextualRecommendations: (Boolean) -> Unit,
    recallMode: RecallMode,
    onSetRecallMode: (RecallMode) -> Unit,
    widgetInstallUiState: MemoriesWidgetInstallUiState,
    onAddWidgetToHomeScreen: () -> Unit,
    onAddWidgetKind: (HomeWidgetKind) -> Unit = { onAddWidgetToHomeScreen() },
    widgetContentTypes: Set<WidgetContentType>,
    onToggleContentType: (WidgetContentType, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    captureModeState: DefaultCaptureModeState = DefaultCaptureModeState.Loading,
    onCaptureModeSelected: (EntryStartMode) -> Unit = {},
    saveFailed: Boolean = false,
) {
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)
    SettingsScaffold(
        title = stringResource(Res.string.memories),
        onBack = onBack,
        modifier = modifier,
        secondaryContent = {
            item {
                MemoriesWidgetSection(
                    recallMode = recallMode,
                    onSetRecallMode = onSetRecallMode,
                    widgetInstallUiState = widgetInstallUiState,
                    onAddWidgetKind = onAddWidgetKind,
                    widgetContentTypes = widgetContentTypes,
                    onToggleContentType = onToggleContentType,
                    modifier = edgePadding,
                )
            }
        },
    ) {
        if (saveFailed) item { MemoriesSaveFailedNotice(edgePadding) }
        item {
            DefaultCaptureModeSettingsSection(
                captureModeState,
                onCaptureModeSelected,
                edgePadding,
            )
        }
        item {
            MemoriesRecommendationsSection(
                contextualRecommendationsEnabled = contextualRecommendationsEnabled,
                onToggleContextualRecommendations = onToggleContextualRecommendations,
                onNavigateToRecommendations = onNavigateToRecommendations,
                modifier = edgePadding,
            )
        }
        item {
            Text(
                text = stringResource(Res.string.recommendations_privacy_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = edgePadding,
            )
        }
    }
}

@Composable
private fun MemoriesRecommendationsSection(
    contextualRecommendationsEnabled: Boolean,
    onToggleContextualRecommendations: (Boolean) -> Unit,
    onNavigateToRecommendations: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsSection(
        title = stringResource(Res.string.recommendations),
        modifier = modifier,
    ) {
        LinkedToggleSettingsItem(
            title = stringResource(Res.string.recommendations),
            description =
                stringResource(
                    if (contextualRecommendationsEnabled) {
                        Res.string.recommendations_summary_on
                    } else {
                        Res.string.recommendations_summary_off
                    },
                ),
            checked = contextualRecommendationsEnabled,
            onCheckedChange = onToggleContextualRecommendations,
            onNavigate = onNavigateToRecommendations,
        )
    }
}

@Composable
private fun MemoriesWidgetSection(
    recallMode: RecallMode,
    onSetRecallMode: (RecallMode) -> Unit,
    widgetInstallUiState: MemoriesWidgetInstallUiState,
    onAddWidgetKind: (HomeWidgetKind) -> Unit,
    widgetContentTypes: Set<WidgetContentType>,
    onToggleContentType: (WidgetContentType, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg),
    ) {
        SettingsSubsection(title = stringResource(Res.string.widget_settings)) {
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
                SettingsSection(title = stringResource(Res.string.recall_mode)) {
                    SettingsChoiceItem(
                        title = stringResource(Res.string.recall_mode_on_this_day),
                        description = stringResource(Res.string.recall_mode_on_this_day_description),
                        selected = recallMode == RecallMode.ON_THIS_DAY,
                        onClick = { onSetRecallMode(RecallMode.ON_THIS_DAY) },
                    )
                    SettingsChoiceItem(
                        title = stringResource(Res.string.recall_mode_rediscover),
                        description = stringResource(Res.string.recall_mode_rediscover_description),
                        selected = recallMode == RecallMode.REDISCOVER,
                        onClick = { onSetRecallMode(RecallMode.REDISCOVER) },
                    )
                }

                // Unsupported launchers get no CTA here because a dead-end button is worse
                // than omitting the action entirely.
                Presence(visible = widgetInstallUiState == MemoriesWidgetInstallUiState.Available) {
                    MaterialContainer {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            Text(
                                text = stringResource(Res.string.widget_setup_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = { onAddWidgetKind(HomeWidgetKind.RECALL) },
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(Res.string.widget_add_to_home_screen)) }
                            Button(
                                onClick = { onAddWidgetKind(HomeWidgetKind.FIXED_MEMORY) },
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(Res.string.widget_add_fixed_memory)) }
                            Button(
                                onClick = { onAddWidgetKind(HomeWidgetKind.NEW_ENTRY) },
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(Res.string.widget_add_new_entry)) }
                        }
                    }
                }

                SettingsSection(title = stringResource(Res.string.widget_content_types)) {
                    ToggleSettingsItem(
                        title = stringResource(Res.string.widget_content_type_text),
                        description = stringResource(Res.string.widget_content_type_text_description),
                        checked = WidgetContentType.TEXT in widgetContentTypes,
                        onCheckedChange = { onToggleContentType(WidgetContentType.TEXT, it) },
                    )
                    ToggleSettingsItem(
                        title = stringResource(Res.string.widget_content_type_photos),
                        description = stringResource(Res.string.widget_content_type_photos_description),
                        checked = WidgetContentType.PHOTOS in widgetContentTypes,
                        onCheckedChange = { onToggleContentType(WidgetContentType.PHOTOS, it) },
                    )
                    ToggleSettingsItem(
                        title = stringResource(Res.string.widget_content_type_audio),
                        description = stringResource(Res.string.widget_content_type_audio_description),
                        checked = WidgetContentType.AUDIO in widgetContentTypes,
                        onCheckedChange = { onToggleContentType(WidgetContentType.AUDIO, it) },
                    )
                }
            }
        }
    }
}
