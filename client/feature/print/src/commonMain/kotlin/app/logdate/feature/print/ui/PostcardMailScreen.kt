@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalLayoutDirection
import app.logdate.feature.print.card.BLURRY_DOTS_PER_INCH
import app.logdate.feature.print.card.PhotoPlacement
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.card.loadCardPhoto
import app.logdate.feature.print.card.postcardFile
import app.logdate.feature.print.card.printedDotsPerInch
import app.logdate.feature.print.card.rememberCardPhoto
import app.logdate.feature.print.card.rememberPhotoSample
import app.logdate.feature.print.card.rememberPostcardPainter
import app.logdate.feature.print.photos.CardPhoto
import app.logdate.ui.motion.ContentSwap
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_file_name
import logdate.client.feature.print.generated.resources.print_step_back
import logdate.client.feature.print.generated.resources.print_step_front
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Makes a postcard from one picture and orders it. */
@Composable
internal fun PostcardMailScreen(
    start: PostcardStart,
    onClose: () -> Unit,
    viewModel: PostcardMailViewModel = koinViewModel { parametersOf(start) },
) {
    val state by viewModel.state.collectAsState()
    val photos by viewModel.photos.collectAsState()
    PostcardMailContent(
        state = state,
        photos = photos,
        photo = rememberCardPhoto(state.draft.photoUri),
        sample = rememberPhotoSample(state.draft.photoUri),
        actions = rememberPrintFlowActions(viewModel, stringResource(Res.string.print_file_name), rememberFileMaker(), onClose),
        onEdit = viewModel::edit,
        onChoosePhoto = viewModel::choosePhoto,
    )
}

/** Draws print files from a full-size copy of the picture, away from the main thread. */
@Composable
private fun rememberFileMaker(): suspend (PostcardDraft) -> ByteArray? {
    val context = LocalPlatformContext.current
    val direction = LocalLayoutDirection.current
    val painter = rememberPostcardPainter(MaterialTheme.typography.bodyLarge, isForFile = true)
    return remember(context, direction, painter) {
        { draft ->
            loadCardPhoto(context, draft.photoUri, isForFile = true)?.let { photo ->
                withContext(Dispatchers.Default) { postcardFile(draft, photo, painter, direction) }
            }
        }
    }
}

/**
 * @param photos the pictures that can go on the front
 * @param photo the chosen one, or null until it has loaded
 * @param sample a small copy of [photo] that its colors can be read from
 */
@Composable
internal fun PostcardMailContent(
    state: PrintFlowState<PostcardDraft>,
    photos: List<CardPhoto>,
    photo: Painter?,
    sample: Painter?,
    actions: PrintFlowActions,
    onEdit: ((PostcardDraft) -> PostcardDraft) -> Unit,
    onChoosePhoto: (CardPhoto) -> Unit,
) {
    val isBackFirst = state.step == PrintStep.Back || state.step == PrintStep.Address
    val card =
        CardOnStage(
            draft = state.draft,
            photo = photo,
            painter = rememberPostcardPainter(MaterialTheme.typography.bodyLarge),
            addressLines = state.addressLines(),
            photoDescription = photos.find { it.uri == state.draft.photoUri }?.altText.orEmpty(),
        )
    PrintFlowContent(
        state = state,
        actions = actions,
        sample = sample,
        makingTitle = { stringResource(if (it == PrintStep.Back) Res.string.print_step_back else Res.string.print_step_front) },
        stage = { modifier, room, isCelebrated ->
            PostcardStage(
                card = card,
                room = room,
                modifier = modifier,
                isBackFirst = isBackFirst,
                isCelebrated = isCelebrated,
                onPlace =
                    { change: (PhotoPlacement) -> PhotoPlacement ->
                        onEdit { it.copy(placement = change(it.placement)) }
                    }.takeIf { state.step == PrintStep.Front && !state.draft.isFinished },
            )
        },
        making = { shown -> SidePanel(shown, card, photos, onEdit, onChoosePhoto) },
        preview = { close -> PostcardPreview(card, startsOnBack = isBackFirst, onClose = close) },
    )
}

/** The choices for the side being made. */
@Composable
private fun SidePanel(
    state: PrintFlowState<PostcardDraft>,
    card: CardOnStage,
    photos: List<CardPhoto>,
    onEdit: ((PostcardDraft) -> PostcardDraft) -> Unit,
    onChoosePhoto: (CardPhoto) -> Unit,
) {
    ContentSwap(state, contentKey = { it.step }) { shown ->
        val draft = shown.draft
        if (shown.step == PrintStep.Back) {
            PanelSection { BackPanel(draft, card.painter.fits(draft.message, draft.messageStyle), onEdit) }
        } else {
            PanelSection { FrontPanel(draft, photos, card.printsSoft(), onChoosePhoto, onEdit) }
        }
    }
}

/** The name and address to show on the back: the first person picked, or the one being typed. */
private fun PrintFlowState<*>.addressLines(): List<String> {
    val person = recipients.firstOrNull() ?: form ?: return emptyList()
    return (listOf(person.name) + person.lines()).filter { it.isNotBlank() }
}

private fun CardOnStage.printsSoft(): Boolean {
    val size = photo?.intrinsicSize ?: return false
    if (draft.isFinished || size.width.isNaN() || size.width <= 0f || size.height <= 0f) return false
    return printedDotsPerInch(draft.placement, draft.frontLayout(photo).photo, size.width, size.height) < BLURRY_DOTS_PER_INCH
}
