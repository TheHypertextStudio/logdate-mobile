@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.logdate.feature.library.ui.components.MediaThumbnailGrid
import app.logdate.ui.common.StatusMessage
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.step.StepMark
import app.logdate.ui.step.StepMarkTone
import app.logdate.ui.theme.Spacing
import app.logdate.ui.workspace.PanelContainment
import app.logdate.ui.workspace.WorkspacePanel
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.library_empty_add_photos
import logdate.client.feature.library.generated.resources.library_empty_body
import logdate.client.feature.library.generated.resources.library_empty_headline
import logdate.client.feature.library.generated.resources.library_error_body
import logdate.client.feature.library.generated.resources.library_error_headline
import logdate.client.feature.library.generated.resources.library_permission_required_body
import logdate.client.feature.library.generated.resources.library_permission_required_headline
import logdate.client.ui.generated.resources.common_try_again
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

const val LIBRARY_ADD_PHOTOS_TAG = "library_add_photos"

/**
 * The main content surface for the library.
 *
 * Uses `surface` color so the panel sits visually above the shell background.
 * The same panel renders for all states (loading, empty, content) so layout is
 * consistent regardless of data availability.
 */
@Composable
fun LibraryPanel(
    state: LibraryUiState,
    onItemClick: (Uuid) -> Unit,
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier,
    onAddPhotos: (() -> Unit)? = null,
) {
    BoxWithConstraints(modifier = modifier) {
        WorkspacePanel(Modifier.fillMaxSize(), containment = PanelContainment.Collection) {
            val showLoading = state is LibraryUiState.Loading
            LibraryLoadingPlaceholder(isVisible = showLoading)
            AnimatedVisibility(
                visible = !showLoading,
                enter = fadeIn(animationSpec = tween(200)),
                exit = fadeOut(animationSpec = tween(200)),
            ) {
                ContentSwap(
                    targetState = state,
                    modifier = Modifier.fillMaxSize(),
                    contentKey = { it::class },
                ) { shownState ->
                    when (shownState) {
                        is LibraryUiState.Loading -> {
                            // Handled by placeholder above
                        }

                        is LibraryUiState.PermissionRequired -> {
                            LibraryEmptyState(
                                headline = stringResource(Res.string.library_permission_required_headline),
                                body = stringResource(Res.string.library_permission_required_body),
                            )
                        }

                        is LibraryUiState.Empty -> {
                            LibraryEmptyState(
                                headline = stringResource(Res.string.library_empty_headline),
                                body = stringResource(Res.string.library_empty_body),
                                onAddPhotos = onAddPhotos,
                            )
                        }

                        is LibraryUiState.Error -> {
                            LibraryEmptyState(
                                headline = stringResource(Res.string.library_error_headline),
                                body = stringResource(Res.string.library_error_body),
                                onRetry = onRetry,
                            )
                        }

                        is LibraryUiState.Content -> {
                            MediaThumbnailGrid(
                                groups = shownState.groups,
                                onItemClick = onItemClick,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Placeholder shimmer shown while the library is loading.
 */
@Composable
private fun LibraryLoadingPlaceholder(
    isVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        // Empty for now — can be replaced with a shimmer grid
    }
}

/**
 * Empty state with a friendly illustration and message, displayed inside the library panel.
 */
@Composable
private fun LibraryEmptyState(
    headline: String,
    body: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onAddPhotos: (() -> Unit)? = null,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = Spacing.xl),
        contentAlignment = Alignment.Center,
    ) {
        StatusMessage(
            title = headline,
            body = body,
            mark = StepMark(MaterialShapes.Flower, StepMarkTone.Secondary),
            action =
                if (onRetry != null || onAddPhotos != null) {
                    {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            @StaticBranch(StaticBranchReason.OptionalSlot)
                            if (onRetry != null) {
                                Button(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
                                    Text(stringResource(UiRes.string.common_try_again))
                                }
                            }
                            // An empty library is where someone looks for photos they already
                            // have, so this is where bringing them in is offered.
                            @StaticBranch(StaticBranchReason.OptionalSlot)
                            if (onAddPhotos != null) {
                                FilledTonalButton(
                                    onClick = onAddPhotos,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.testTag(LIBRARY_ADD_PHOTOS_TAG),
                                ) {
                                    Text(stringResource(Res.string.library_empty_add_photos))
                                }
                            }
                        }
                    }
                } else {
                    null
                },
        ) {
            Icon(painter = PlatformIcons.camera(), contentDescription = null, modifier = Modifier.size(36.dp))
        }
    }
}
