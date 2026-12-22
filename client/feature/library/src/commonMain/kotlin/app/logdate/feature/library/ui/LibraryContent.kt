@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.library.ui.components.MediaThumbnailGrid
import app.logdate.ui.LocalSharedTransitionScope
import app.logdate.ui.common.MultiSelectState
import app.logdate.ui.common.StatusMessage
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.common.rememberMultiSelectState
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.step.StepMark
import app.logdate.ui.step.StepMarkTone
import app.logdate.ui.theme.Spacing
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
 * Draws inside the collection panel that [LibraryScreenContent] provides. Every state, loading
 * included, fills the panel, so the Library is never an empty surface.
 *
 * @param picks What is picked in the grid.
 * @param bottomClearance The height of anything floating over the bottom of the panel.
 * @param photoSize How big photos are drawn.
 * @param shrinksWhenFast Whether photos shrink to months and years during a fast scroll.
 * @param openItem The item open beside the grid.
 * @param itemToShow An item, or an entry that holds one, to scroll to as soon as it is in the grid.
 */
@Composable
fun LibraryPanel(
    state: LibraryUiState,
    onItemClick: (Uuid) -> Unit,
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier,
    onAddPhotos: (() -> Unit)? = null,
    picks: MultiSelectState = rememberMultiSelectState(),
    bottomClearance: Dp = 0.dp,
    photoSize: LibraryPhotoSize = LibraryPhotoSize.Medium,
    shrinksWhenFast: Boolean = true,
    onPhotoSizeChange: (LibraryPhotoSize) -> Unit = {},
    openItem: Uuid? = null,
    itemToShow: Uuid? = null,
    onItemShown: (Uuid) -> Unit = {},
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    // LibraryScreenContent already places this inside the collection panel; a second panel here
    // nested its own bounds inside the first and added nothing the person could see.
    ContentSwap(
        targetState = state,
        modifier = modifier,
        contentKey = LibraryUiState::contentKey,
    ) { shownState ->
        // While one order or kind replaces another, a photo in both would be there twice.
        val sharedTransition = LocalSharedTransitionScope.current.takeIf { shownState.contentKey() == state.contentKey() }
        when (shownState) {
            is LibraryUiState.Loading -> {
                LibraryLoading()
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
                CompositionLocalProvider(LocalSharedTransitionScope provides sharedTransition) {
                    MediaThumbnailGrid(
                        groups = shownState.groups,
                        onItemClick = onItemClick,
                        modifier = Modifier.fillMaxSize(),
                        multiSelectState = picks,
                        bottomClearance = bottomClearance,
                        photoSize = photoSize,
                        shrinksWhenFast = shrinksWhenFast,
                        onPhotoSizeChange = onPhotoSizeChange,
                        openItem = openItem,
                        itemToShow = itemToShow,
                        onItemShown = onItemShown,
                        onMakeSticker = onMakeSticker,
                    )
                }
            }
        }
    }
}

/** Changes with what is on show, so choosing another order or kind starts at the top of it. */
private fun LibraryUiState.contentKey(): Any =
    when (this) {
        is LibraryUiState.Content -> menus.kind to groups.firstOrNull()?.title?.let { it::class }
        else -> this::class
    }

/** Shown while the Library reads its media, so the panel is never empty and unexplained. */
@Composable
private fun LibraryLoading() {
    Box(Modifier.fillMaxSize().testTag(LIBRARY_LOADING_TAG), contentAlignment = Alignment.Center) {
        LoadingIndicator(Modifier.loadingDescription())
    }
}

/** Test tag on the Library's loading state. */
const val LIBRARY_LOADING_TAG = "library_loading"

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
