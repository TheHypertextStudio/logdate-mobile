@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.ToggleSettingsItem
import app.logdate.ui.platform.rememberSystemReduceMotion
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
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)
    SettingsScaffold(
        title = stringResource(Res.string.library_settings),
        onBack = onBack,
        modifier = modifier,
        secondaryContent = {
            item {
                LibraryBrowsingSection(
                    shrinksWhenFast = shrinksWhenFast,
                    onSetShrinksWhenFast = onSetShrinksWhenFast,
                    modifier = edgePadding,
                )
            }
        },
    ) {
        item {
            LibraryGeneralSection(
                isLibraryEnabled = isLibraryEnabled,
                onSetLibraryEnabled = onSetLibraryEnabled,
                modifier = edgePadding,
            )
        }
    }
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
