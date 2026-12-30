@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.journals.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.common.MaterialCard
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import logdate.client.feature.journal.generated.resources.Res
import logdate.client.feature.journal.generated.resources.journal_delete_action
import logdate.client.feature.journal.generated.resources.journal_delete_permanent_description
import logdate.client.feature.journal.generated.resources.journal_settings_title
import logdate.client.feature.journal.generated.resources.save_changes
import logdate.client.ui.generated.resources.common_cancel
import logdate.client.ui.generated.resources.common_delete
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * A settings screen that allows a user to change various properties of a journal.
 */
@Composable
fun JournalSettingsScreen(
    journalId: Uuid,
    onGoBack: () -> Unit,
    onJournalDeleted: () -> Unit = {},
    viewModel: JournalSettingsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var openDeleteConfirmation by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(journalId) {
        viewModel.setSelectedJournalId(journalId)
    }

    JournalSettingsScreenContent(
        uiState = state,
        onGoBack = onGoBack,
        onNameChange = viewModel::updateJournalName,
        onDescriptionChange = viewModel::updateJournalDescription,
        onSaveChanges = { viewModel.saveJournalChanges { onGoBack() } },
        onShareJournal = if (viewModel.canShareJournalLink) viewModel::shareJournal else null,
        onRequestDelete = { openDeleteConfirmation = true },
        showDeleteConfirmation = openDeleteConfirmation,
        onDismissDeleteConfirmation = { openDeleteConfirmation = false },
        onConfirmDelete = {
            viewModel.deleteJournal {
                openDeleteConfirmation = false
                onJournalDeleted()
            }
        },
    )
}

@Composable
fun JournalSettingsScreenContent(
    uiState: JournalSettingsUiState,
    onGoBack: () -> Unit,
    onNameChange: (String) -> Unit = {},
    onDescriptionChange: (String) -> Unit = {},
    onSaveChanges: () -> Unit = {},
    onShareJournal: (() -> Unit)? = null,
    onRequestDelete: () -> Unit = {},
    showDeleteConfirmation: Boolean = false,
    onDismissDeleteConfirmation: () -> Unit = {},
    onConfirmDelete: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    ContentSwap(
        targetState = uiState,
        contentKey = { it::class },
    ) { state ->
        when (state) {
            is JournalSettingsUiState.Unknown -> {
                SettingsScaffold(
                    title = stringResource(Res.string.journal_settings_title),
                    onBack = onGoBack,
                    modifier = modifier,
                ) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.xl),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingIndicator(Modifier.loadingDescription())
                        }
                    }
                }
            }

            is JournalSettingsUiState.Loaded -> {
                SettingsScaffold(
                    title = stringResource(Res.string.journal_settings_title),
                    onBack = onGoBack,
                    modifier = modifier,
                    actions = {
                        SaveChangesAction(
                            visible = state.hasUnsavedChanges,
                            onSaveChanges = onSaveChanges,
                        )
                    },
                    secondaryContent = {
                        journalSettingsEditItems(
                            uiState = state,
                            canShareJournal = onShareJournal != null,
                            onNameChange = onNameChange,
                            onDescriptionChange = onDescriptionChange,
                            onRequestDelete = onRequestDelete,
                        )
                    },
                ) {
                    journalSettingsOverviewItems(
                        uiState = state,
                        onShareJournal = onShareJournal,
                    )
                }

                Presence(visible = showDeleteConfirmation, axis = PresenceAxis.None) {
                    HingeAwareDeleteConfirmation(
                        onDismissRequest = onDismissDeleteConfirmation,
                        onConfirmation = onConfirmDelete,
                    )
                }
            }
        }
    }
}

@Composable
private fun SaveChangesAction(
    visible: Boolean,
    onSaveChanges: () -> Unit,
) {
    val visibilityState =
        remember(visible) {
            MutableTransitionState(!visible).apply {
                targetState = visible
            }
        }

    AnimatedVisibility(
        visibleState = visibilityState,
        enter =
            fadeIn(animationSpec = tween(150, easing = FastOutSlowInEasing)) +
                scaleIn(
                    initialScale = 0.8f,
                    animationSpec =
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow,
                        ),
                ),
        exit =
            scaleOut(targetScale = 0.8f, animationSpec = tween(100)) +
                fadeOut(animationSpec = tween(100)),
    ) {
        IconButton(onClick = onSaveChanges) {
            Icon(
                imageVector = Icons.Rounded.Save,
                contentDescription = stringResource(Res.string.save_changes),
            )
        }
    }
}

@Composable
private fun HingeAwareDeleteConfirmation(
    onDismissRequest: () -> Unit,
    onConfirmation: () -> Unit,
) {
    FoldableBookLayout(
        modifier = Modifier.fillMaxSize(),
        startPane = {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.32f)),
            )
        },
        endPane = {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.32f))
                        .padding(Spacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                DeleteConfirmationCard(
                    onDismissRequest = onDismissRequest,
                    onConfirmation = onConfirmation,
                )
            }
        },
        standardContent = {
            DeleteConfirmationDialog(
                onDismissRequest = onDismissRequest,
                onConfirmation = onConfirmation,
            )
        },
    )
}

@Composable
private fun DeleteConfirmationCard(
    onDismissRequest: () -> Unit,
    onConfirmation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MaterialCard(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentPadding = SettingsDefaults.CardPadding,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(Res.string.journal_delete_action),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.headingText(),
            )
            Text(
                text = stringResource(Res.string.journal_delete_permanent_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(UiRes.string.common_cancel))
                }
                TextButton(
                    onClick = onConfirmation,
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(UiRes.string.common_delete))
                }
            }
        }
    }
}
