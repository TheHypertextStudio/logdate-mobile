@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.profile.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.logdate.client.text.resolve
import app.logdate.feature.core.streak.CampfireViewModel
import app.logdate.shared.model.profile.LogDateProfile
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.streak.CampfirePresentation
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.profile
import logdate.client.feature.core.generated.resources.profile_updated_successfully
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onNavigateToBirthday: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = koinViewModel(),
    campfireViewModel: CampfireViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val campfire by campfireViewModel.presentation.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val profileUpdatedMessage = stringResource(Res.string.profile_updated_successfully)

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { message ->
            snackbarHostState.showSnackbar(message.resolve())
            viewModel.clearError()
        }
    }

    LaunchedEffect(uiState.updateState) {
        if (uiState.updateState is ProfileUpdateState.Success) {
            snackbarHostState.showSnackbar(profileUpdatedMessage)
            viewModel.clearUpdateState()
        } else if (uiState.updateState is ProfileUpdateState.Error) {
            snackbarHostState.showSnackbar((uiState.updateState as ProfileUpdateState.Error).message.resolve())
            viewModel.clearUpdateState()
        }
    }

    ProfileScreenContent(
        uiState = uiState,
        campfire = campfire,
        onBack = onBack,
        onNavigateToBirthday = onNavigateToBirthday,
        onStartEditingDisplayName = viewModel::startEditingDisplayName,
        onCancelEditing = viewModel::cancelEditing,
        onSaveDisplayName = viewModel::saveDisplayName,
        onSaveBio = viewModel::saveBio,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
    )
}

@Composable
fun ProfileScreenContent(
    uiState: ProfileUiState,
    campfire: CampfirePresentation? = null,
    onBack: () -> Unit,
    onNavigateToBirthday: () -> Unit,
    onStartEditingDisplayName: () -> Unit,
    onCancelEditing: () -> Unit,
    onSaveDisplayName: (String) -> Unit,
    onSaveBio: (String) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val profile =
        createProfileDisplayModel(
            localProfile = uiState.localProfile,
            account = uiState.account,
            userData = uiState.userData,
        )
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)

    SettingsScaffold(
        title = stringResource(Res.string.profile),
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        secondaryContent = {
            if (!uiState.isLoading) {
                item {
                    ProfilePersonalInformationSection(
                        profile = profile,
                        onNavigateToBirthday = onNavigateToBirthday,
                        onSaveBio = onSaveBio,
                    )
                }

                if (campfire != null) {
                    item {
                        ProfileCampfireSection(campfire = campfire)
                    }
                }

                if (profile.hasCloudAccount) {
                    item {
                        ProfileAccountInformationSection(profile = profile)
                    }
                }
            }
        },
    ) {
        if (uiState.isLoading) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.xl),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator(Modifier.loadingDescription())
                }
            }
        } else {
            if (uiState.updateState is ProfileUpdateState.Updating) {
                item {
                    LinearWavyProgressIndicator(
                        modifier = edgePadding.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            item {
                ProfileHeader(
                    profile = profile,
                    editState = uiState.editState,
                    onStartEditingDisplayName = onStartEditingDisplayName,
                    onCancelEditing = onCancelEditing,
                    onSaveDisplayName = onSaveDisplayName,
                    modifier = edgePadding.padding(vertical = Spacing.lg),
                )
            }
        }
    }
}

@Preview
@Composable
fun ProfileScreenContentPreview() {
    ProfileScreenContent(
        uiState =
            ProfileUiState(
                localProfile =
                    LogDateProfile(
                        displayName = "John Doe",
                        birthday = null,
                    ),
                account = null,
                userData = null,
                isLoading = false,
                editState = ProfileEditState.None,
                updateState = ProfileUpdateState.Idle,
            ),
        onBack = {},
        onNavigateToBirthday = {},
        onStartEditingDisplayName = {},
        onCancelEditing = {},
        onSaveDisplayName = {},
        onSaveBio = {},
        snackbarHostState = SnackbarHostState(),
    )
}
