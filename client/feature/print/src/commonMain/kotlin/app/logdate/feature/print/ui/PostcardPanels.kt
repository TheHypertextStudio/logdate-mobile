@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.logdate.feature.print.card.FrontStyle
import app.logdate.feature.print.card.MessageStyle
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.photos.CardPhoto
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import coil3.compose.AsyncImage
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_canvas_front
import logdate.client.feature.print.generated.resources.print_caption
import logdate.client.feature.print.generated.resources.print_edge_to_edge
import logdate.client.feature.print.generated.resources.print_framed
import logdate.client.feature.print.generated.resources.print_handwritten
import logdate.client.feature.print.generated.resources.print_message
import logdate.client.feature.print.generated.resources.print_message_hint
import logdate.client.feature.print.generated.resources.print_message_long
import logdate.client.feature.print.generated.resources.print_optional
import logdate.client.feature.print.generated.resources.print_photo
import logdate.client.feature.print.generated.resources.print_photo_number
import logdate.client.feature.print.generated.resources.print_reposition
import logdate.client.feature.print.generated.resources.print_small_photo
import logdate.client.feature.print.generated.resources.print_typed
import org.jetbrains.compose.resources.stringResource

/** Which picture is on the front, and how. */
@Composable
internal fun FrontPanel(
    draft: PostcardDraft,
    photos: List<CardPhoto>,
    printsSoft: Boolean,
    onChoosePhoto: (CardPhoto) -> Unit,
    onEdit: ((PostcardDraft) -> PostcardDraft) -> Unit,
) {
    Presence(visible = photos.size > 1) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            SectionLabel(stringResource(Res.string.print_photo))
            PhotoStrip(photos, draft.photoUri, onChoosePhoto)
        }
    }
    ContentSwap(draft.isFinished) { isFinished ->
        if (isFinished) {
            Hint(stringResource(Res.string.print_canvas_front))
        } else {
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
                JoinedChoice(
                    options = listOf(FrontStyle.EdgeToEdge, FrontStyle.Framed),
                    selected = draft.style,
                    label = { stringResource(if (it == FrontStyle.Framed) Res.string.print_framed else Res.string.print_edge_to_edge) },
                    onSelect = { style -> onEdit { it.copy(style = style) } },
                )
                FilledTextField(
                    value = draft.caption,
                    onValueChange = { caption -> onEdit { it.copy(caption = caption) } },
                    label = { Text(stringResource(Res.string.print_caption)) },
                    placeholder = { Text(stringResource(Res.string.print_optional)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                ContentSwap(printsSoft) {
                    Hint(stringResource(if (it) Res.string.print_small_photo else Res.string.print_reposition))
                }
            }
        }
    }
}

@Composable
internal fun PhotoStrip(
    photos: List<CardPhoto>,
    chosenUri: String,
    onChoose: (CardPhoto) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        itemsIndexed(photos, key = { _, photo -> photo.uri }) { index, photo ->
            val isChosen = photo.uri == chosenUri
            val corner by animateDpAsState(
                if (isChosen) 26.dp else 14.dp,
                MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "Photo corner",
            )
            val ring by animateDpAsState(if (isChosen) 2.dp else 0.dp, MaterialTheme.motionScheme.fastEffectsSpec(), label = "Photo ring")
            val ringColor = MaterialTheme.colorScheme.primary
            AsyncImage(
                model = photo.uri,
                contentDescription = photo.altText.ifBlank { stringResource(Res.string.print_photo_number, index + 1) },
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .size(ThumbSize)
                        .then(if (ring > 0.dp) Modifier.border(ring, ringColor, RoundedCornerShape(corner)) else Modifier)
                        .padding(ring * 2)
                        .clip(RoundedCornerShape((corner - ring * 2).coerceAtLeast(0.dp)))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .selectable(selected = isChosen, role = Role.RadioButton) { onChoose(photo) },
            )
        }
    }
}

/** The message, and what it looks like it was written with. */
@Composable
internal fun BackPanel(
    draft: PostcardDraft,
    fits: Boolean,
    onEdit: ((PostcardDraft) -> PostcardDraft) -> Unit,
) {
    FilledTextField(
        value = draft.message,
        onValueChange = { message -> onEdit { it.copy(message = message) } },
        label = { Text(stringResource(Res.string.print_message)) },
        placeholder = { Text(stringResource(Res.string.print_message_hint)) },
        isError = !fits,
        supportingText = if (fits) null else ({ Text(stringResource(Res.string.print_message_long)) }),
        singleLine = false,
        minLines = 4,
        maxLines = 10,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
    JoinedChoice(
        options = MessageStyle.entries,
        selected = draft.messageStyle,
        label = { stringResource(if (it == MessageStyle.Handwritten) Res.string.print_handwritten else Res.string.print_typed) },
        onSelect = { style -> onEdit { it.copy(messageStyle = style) } },
    )
}

private val ThumbSize = 76.dp
