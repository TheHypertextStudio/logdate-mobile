@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.ToggleSettingsItem
import app.logdate.ui.common.headingText
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.library_settings
import logdate.client.feature.core.generated.resources.library_settings_browsing
import logdate.client.feature.core.generated.resources.library_settings_enable
import logdate.client.feature.core.generated.resources.library_settings_general
import logdate.client.feature.core.generated.resources.library_settings_shrink_when_fast
import logdate.client.feature.core.generated.resources.library_settings_shrink_when_fast_description
import logdate.client.feature.core.generated.resources.library_settings_shrink_when_fast_reduced
import logdate.client.feature.core.generated.resources.library_settings_tab_hidden
import logdate.client.feature.core.generated.resources.library_settings_tab_visible
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Settings screen for the Library feature.
 *
 * Shows or hides the Library tab, and turns off photos shrinking during a fast scroll.
 */
@Composable
fun LibrarySettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibrarySettingsViewModel = koinViewModel(),
) {
    val isLibraryEnabled by viewModel.isLibraryEnabled.collectAsStateWithLifecycle()
    val shrinksWhenFast by viewModel.shrinksWhenFast.collectAsStateWithLifecycle()

    LibrarySettingsContent(
        onBack = onBack,
        isLibraryEnabled = isLibraryEnabled,
        onSetLibraryEnabled = viewModel::setLibraryEnabled,
        shrinksWhenFast = shrinksWhenFast,
        onSetShrinksWhenFast = viewModel::setShrinksWhenFast,
        modifier = modifier,
    )
}

@Composable
fun LibrarySettingsContent(
    onBack: () -> Unit,
    isLibraryEnabled: Boolean,
    onSetLibraryEnabled: (Boolean) -> Unit,
    shrinksWhenFast: Boolean,
    onSetShrinksWhenFast: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    FoldableBookLayout(
        modifier = modifier.fillMaxSize(),
        minPaneWidth = 320.dp,
        startPane = {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(Res.string.library_settings),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.headingText().padding(horizontal = Spacing.lg),
                )
                Text(
                    text =
                        if (isLibraryEnabled) {
                            stringResource(Res.string.library_settings_tab_visible)
                        } else {
                            stringResource(Res.string.library_settings_tab_hidden)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                )
            }
        },
        endPane = {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = Spacing.lg),
            ) {
                LibraryGeneralSection(
                    isLibraryEnabled = isLibraryEnabled,
                    onSetLibraryEnabled = onSetLibraryEnabled,
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                )
                LibraryBrowsingSection(
                    shrinksWhenFast = shrinksWhenFast,
                    onSetShrinksWhenFast = onSetShrinksWhenFast,
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                )
            }
        },
        standardContent = {
            SettingsScaffold(
                title = stringResource(Res.string.library_settings),
                onBack = onBack,
                modifier = modifier,
            ) {
                item {
                    LibraryGeneralSection(
                        isLibraryEnabled = isLibraryEnabled,
                        onSetLibraryEnabled = onSetLibraryEnabled,
                        modifier = Modifier.padding(horizontal = Spacing.lg),
                    )
                }
                item {
                    LibraryBrowsingSection(
                        shrinksWhenFast = shrinksWhenFast,
                        onSetShrinksWhenFast = onSetShrinksWhenFast,
                        modifier = Modifier.padding(horizontal = Spacing.lg),
                    )
                }
            }
        },
    )
}

@Composable
private fun LibraryGeneralSection(
    isLibraryEnabled: Boolean,
    onSetLibraryEnabled: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsSection(
        title = stringResource(Res.string.library_settings_general),
        modifier = modifier,
    ) {
        ToggleSettingsItem(
            title = stringResource(Res.string.library_settings_enable),
            description =
                if (isLibraryEnabled) {
                    stringResource(Res.string.library_settings_tab_visible)
                } else {
                    stringResource(Res.string.library_settings_tab_hidden)
                },
            checked = isLibraryEnabled,
            onCheckedChange = onSetLibraryEnabled,
        )
    }
}

@Composable
private fun LibraryBrowsingSection(
    shrinksWhenFast: Boolean,
    onSetShrinksWhenFast: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsSection(
        title = stringResource(Res.string.library_settings_browsing),
        modifier = modifier,
    ) {
        ToggleSettingsItem(
            title = stringResource(Res.string.library_settings_shrink_when_fast),
            description =
                stringResource(
                    if (rememberSystemReduceMotion().value) {
                        Res.string.library_settings_shrink_when_fast_reduced
                    } else {
                        Res.string.library_settings_shrink_when_fast_description
                    },
                ),
            checked = shrinksWhenFast,
            onCheckedChange = onSetShrinksWhenFast,
        )
    }
}
