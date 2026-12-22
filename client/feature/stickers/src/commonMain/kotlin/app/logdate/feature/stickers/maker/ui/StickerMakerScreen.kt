@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.stickers.maker.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.feature.stickers.maker.StickerMakerError
import app.logdate.feature.stickers.maker.StickerMakerState
import app.logdate.feature.stickers.maker.StickerMakerViewModel
import app.logdate.feature.stickers.maker.launch.rememberSystemPhotoPicker
import app.logdate.feature.stickers.navigation.StickerMakerRoute
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.workspace.PanelHeader
import app.logdate.ui.workspace.WorkspacePanel
import logdate.client.feature.stickers.generated.resources.Res
import logdate.client.feature.stickers.generated.resources.sticker_maker_close
import logdate.client.feature.stickers.generated.resources.sticker_maker_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

/** The sticker maker route: owns its view model and the platform photo launchers. */
@Composable
fun StickerMakerScreen(
    route: StickerMakerRoute,
    onClose: () -> Unit,
    onShare: ((stickerId: Uuid) -> Unit)? = null,
    onPrint: ((stickerId: Uuid) -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: StickerMakerViewModel = koinViewModel(parameters = { parametersOf(route) }),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val choosePhoto =
        rememberSystemPhotoPicker(
            onPhoto = viewModel::importPhoto,
            onCancel = {},
            onError = { viewModel.onPhotoUnavailable(StickerMakerError.PhotoNotImported) },
        )
    StickerMakerContent(
        state = state,
        actions =
            StickerMakerActions(
                onChoosePhoto = choosePhoto,
                onRetry = viewModel::retry,
                onStartOver = viewModel::chooseAnotherPhoto,
                onSave = viewModel::save,
                onDone = onClose,
                onShare = onShare,
                onPrint = onPrint,
            ),
        onClose = onClose,
        modifier = modifier,
    )
}

/** Everything the maker's screens can ask for. A null launcher, share or print action hides its button. */
@Immutable
data class StickerMakerActions(
    val onChoosePhoto: (() -> Unit)? = null,
    val onRetry: () -> Unit = {},
    val onStartOver: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onDone: () -> Unit = {},
    val onShare: ((stickerId: Uuid) -> Unit)? = null,
    val onPrint: ((stickerId: Uuid) -> Unit)? = null,
)

/**
 * The maker in one working panel. `ActivityRouteFrame`, applied because the route's metadata is a
 * `Detail` presentation, supplies the insets and placement.
 */
@Composable
fun StickerMakerContent(
    state: StickerMakerState,
    actions: StickerMakerActions,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WorkspacePanel(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PanelHeader(
                title = stringResource(Res.string.sticker_maker_title),
                actions = {
                    IconButton(onClick = onClose) {
                        Icon(PlatformIcons.close(), contentDescription = stringResource(Res.string.sticker_maker_close))
                    }
                },
            )
            ContentSwap(
                targetState = state,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentKey = { it::class },
            ) { shown ->
                when (shown) {
                    StickerMakerState.Start -> StickerMakerStartContent(onChoosePhoto = actions.onChoosePhoto)
                    is StickerMakerState.Preparing -> StickerMakerProgress(shown.step)
                    is StickerMakerState.Styling -> StickerStylingContent(shown, actions)
                    is StickerMakerState.Saving -> StickerSavingContent(shown)
                    is StickerMakerState.Saved -> StickerSavedContent(shown, actions)
                    is StickerMakerState.Failed -> StickerFailedContent(shown, actions)
                }
            }
        }
    }
}
