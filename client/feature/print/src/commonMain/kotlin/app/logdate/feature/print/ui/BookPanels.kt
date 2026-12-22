@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.logdate.feature.print.book.BookCover
import app.logdate.feature.print.book.BookDraft
import app.logdate.feature.print.book.BookItem
import app.logdate.feature.print.book.BookPage
import app.logdate.feature.print.book.BookSource
import app.logdate.feature.print.book.PageStyle
import app.logdate.feature.print.card.FrontStyle
import app.logdate.feature.print.photos.CardPhoto
import app.logdate.feature.print.product.PrintProducts
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.PrintedColors
import app.logdate.ui.theme.Spacing
import coil3.compose.AsyncImage
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_blank_pages
import logdate.client.feature.print.generated.resources.print_caption
import logdate.client.feature.print.generated.resources.print_cover_photo
import logdate.client.feature.print.generated.resources.print_edge_to_edge
import logdate.client.feature.print.generated.resources.print_framed
import logdate.client.feature.print.generated.resources.print_heading
import logdate.client.feature.print.generated.resources.print_journal_entries
import logdate.client.feature.print.generated.resources.print_left_out
import logdate.client.feature.print.generated.resources.print_more_pages
import logdate.client.feature.print.generated.resources.print_no_sources
import logdate.client.feature.print.generated.resources.print_optional
import logdate.client.feature.print.generated.resources.print_photo
import logdate.client.feature.print.generated.resources.print_remove_page
import logdate.client.feature.print.generated.resources.print_start_from
import logdate.client.feature.print.generated.resources.print_tap_page
import logdate.client.feature.print.generated.resources.print_text
import logdate.client.feature.print.generated.resources.print_title
import logdate.client.feature.print.generated.resources.print_two_pages
import logdate.client.feature.print.generated.resources.print_your_year
import logdate.client.ui.generated.resources.common_done
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** What someone can do with a book while they make it. */
internal class BookActions(
    val onChoose: (BookSource) -> Unit,
    val onOpenAt: (Int) -> Unit,
    val onSelect: (Int?) -> Unit,
    val onChange: ((BookItem) -> BookItem) -> Unit,
    val onRemove: () -> Unit,
    val onRename: (String) -> Unit,
    val onChangeCover: ((BookCover) -> BookCover) -> Unit,
)

/** Everything a book can be made from. */
@Composable
internal fun SourcePanel(
    draft: BookDraft,
    desk: BookDesk,
    onChoose: (BookSource) -> Unit,
) {
    SectionLabel(stringResource(Res.string.print_start_from))
    Presence(value = desk.sources) { sources ->
        Column(verticalArrangement = PresenceArrangement.spacedBy(2.dp)) {
            val chosen = desk.making ?: draft.source
            sources.forEachIndexed { index, source ->
                val isChosen = source.id == chosen
                ChoiceRow(
                    title = source.title,
                    detail =
                        when (source) {
                            is BookSource.Year -> {
                                stringResource(Res.string.print_your_year)
                            }

                            is BookSource.OfJournal -> {
                                pluralStringResource(
                                    Res.plurals.print_journal_entries,
                                    source.entries,
                                    source.entries,
                                )
                            }
                        },
                    isChosen = isChosen,
                    index = index,
                    count = sources.size,
                    modifier = Modifier.selectable(selected = isChosen, role = Role.RadioButton) { onChoose(source) },
                ) { SourcePicture(source, isMaking = desk.making == source.id) }
            }
            Presence(visible = sources.isEmpty()) { Hint(stringResource(Res.string.print_no_sources)) }
        }
    }
}

@Composable
private fun SourcePicture(
    source: BookSource,
    isMaking: Boolean,
) {
    ContentSwap(isMaking) { isBusy ->
        if (isBusy) {
            LoadingIndicator(Modifier.size(SourcePictureSize).loadingDescription())
        } else {
            AsyncImage(
                source.coverUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .size(SourcePictureSize)
                        .clip(RoundedCornerShape(10.dp))
                        .drawBehind { drawRect(PrintedColors.faintInk) },
            )
        }
    }
}

/** Every opening of the book, or what is on the page that was tapped. */
@Composable
internal fun PagesPanel(
    draft: BookDraft,
    desk: BookDesk,
    thumbs: BookOnStage,
    actions: BookActions,
) {
    ContentSwap(draft.item(desk.selected), contentKey = { it?.id }) { item ->
        when (item) {
            null -> PanelSection { Openings(draft, desk.spread, thumbs, actions.onOpenAt) }
            is BookItem.Picture -> PanelSection { PicturePanel(item, draft, actions) }
            is BookItem.Words -> PanelSection { WordsPanel(item, draft, actions) }
        }
    }
}

@Composable
private fun PicturePanel(
    item: BookItem.Picture,
    draft: BookDraft,
    actions: BookActions,
) {
    ItemHeader(stringResource(Res.string.print_photo), actions)
    JoinedChoice(
        options = PageStyle.entries,
        selected = item.style,
        label = {
            stringResource(
                when (it) {
                    PageStyle.EdgeToEdge -> Res.string.print_edge_to_edge
                    PageStyle.Framed -> Res.string.print_framed
                    PageStyle.TwoPages -> Res.string.print_two_pages
                },
            )
        },
        onSelect = { style -> actions.onChange { if (it is BookItem.Picture) it.copy(style = style) else it } },
    )
    FilledTextField(
        value = item.caption,
        onValueChange = { text -> actions.onChange { if (it is BookItem.Picture) it.copy(caption = text) else it } },
        label = { Text(stringResource(Res.string.print_caption)) },
        placeholder = { Text(stringResource(Res.string.print_optional)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
    RemovePage(draft, actions.onRemove)
}

@Composable
private fun WordsPanel(
    item: BookItem.Words,
    draft: BookDraft,
    actions: BookActions,
) {
    ItemHeader(stringResource(Res.string.print_text), actions)
    FilledTextField(
        value = item.heading,
        onValueChange = { text ->
            actions.onChange { if (it is BookItem.Words) it.copy(heading = text.take(BookDraft.HEADING_MAX)) else it }
        },
        label = { Text(stringResource(Res.string.print_heading)) },
        placeholder = { Text(stringResource(Res.string.print_optional)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
    FilledTextField(
        value = item.text,
        onValueChange = { text -> actions.onChange { if (it is BookItem.Words) it.copy(text = text.take(BookDraft.TEXT_MAX)) else it } },
        label = { Text(stringResource(Res.string.print_text)) },
        placeholder = { Text(stringResource(Res.string.print_optional)) },
        singleLine = false,
        minLines = 4,
        maxLines = 10,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
    RemovePage(draft, actions.onRemove)
}

@Composable
private fun ItemHeader(
    title: String,
    actions: BookActions,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).headingText(), style = MaterialTheme.typography.titleMedium)
        QuietAction(stringResource(UiRes.string.common_done), { actions.onSelect(null) })
    }
}

@Composable
private fun RemovePage(
    draft: BookDraft,
    onRemove: () -> Unit,
) = QuietAction(
    stringResource(Res.string.print_remove_page),
    onRemove,
    enabled = draft.items.size > 1,
    icon = Icons.Outlined.DeleteOutline,
)

@Composable
private fun Openings(
    draft: BookDraft,
    open: Int,
    thumbs: BookOnStage,
    onOpenAt: (Int) -> Unit,
) {
    var shown by rememberSaveable { mutableIntStateOf(FIRST_SHOWN) }
    Hint(stringResource(Res.string.print_tap_page))
    Presence(visible = draft.leftOut > 0) { Hint(pluralStringResource(Res.plurals.print_left_out, draft.leftOut, draft.leftOut)) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ((maxWidth + Spacing.md) / (ThumbMinWidth + Spacing.md)).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            draft.spreads.indices.take(shown).chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    row.forEach { index -> OpeningThumb(index, index == open, thumbs, { onOpenAt(index) }, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    Presence(visible = draft.spreads.size > shown) { QuietAction(stringResource(Res.string.print_more_pages), { shown += MORE_SHOWN }) }
    val blank = draft.blankAtEnd
    Presence(visible = blank > 1) {
        Hint(pluralStringResource(Res.plurals.print_blank_pages, blank, blank, PrintProducts.BOOK_MIN_PAGES))
    }
}

@Composable
private fun OpeningThumb(
    index: Int,
    isOpen: Boolean,
    stage: BookOnStage,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ring by animateDpAsState(if (isOpen) 3.dp else 0.dp, MaterialTheme.motionScheme.fastEffectsSpec(), label = "Pages ring")
    val color = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outlineVariant
    val label = pageNumbers(index, stage.book.pages.size)
    Spacer(
        modifier
            .semantics { contentDescription = label }
            .selectable(selected = isOpen, role = Role.RadioButton, onClick = onOpen)
            .then(if (ring > 0.dp) Modifier.border(ring, color, RoundedCornerShape(8.dp)) else Modifier)
            .padding(5.dp)
            .aspectRatio(2f)
            .drawBehind {
                val spread = stage.book.spreads.getOrNull(index) ?: return@drawBehind
                drawThumbPage(stage, spread.left, left = 0f, outline)
                drawThumbPage(stage, spread.right, left = size.width / 2, outline)
            },
    )
}

private fun DrawScope.drawThumbPage(
    stage: BookOnStage,
    page: BookPage?,
    left: Float,
    outline: Color,
) {
    // Nothing is printed inside the covers.
    if (page == null) return
    val side = size.height
    val trim = PrintProducts.photoBook(PrintProducts.BOOK_MIN_PAGES).trim
    val scale = side / trim.width
    translate(left = left) {
        // White paper can lie on a panel that is nearly white.
        drawRect(outline, size = Size(side, side), style = Stroke(2.dp.toPx()))
        clipRect(right = side) {
            translate(-trim.left * scale, -trim.top * scale) {
                with(stage.painter) { drawPage(page, stage.photoOn(page), scale) }
            }
        }
    }
}

/** The title and the picture on the outside. */
@Composable
internal fun CoverPanel(
    draft: BookDraft,
    actions: BookActions,
) {
    FilledTextField(
        value = draft.title,
        onValueChange = actions.onRename,
        label = { Text(stringResource(Res.string.print_title)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
    val inside = draft.pictures.map { CardPhoto(it.uri, it.altText.ifBlank { it.caption }) }
    // The picture on the cover doesn't have to be in the book.
    val onlyOnCover = draft.cover.uri?.takeIf { uri -> inside.none { it.uri == uri } }
    val photos = listOfNotNull(onlyOnCover?.let { CardPhoto(it) }) + inside
    Presence(visible = photos.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                SectionLabel(stringResource(Res.string.print_cover_photo))
                PhotoStrip(photos, draft.cover.uri.orEmpty(), onChoose = { photo -> actions.onChangeCover { it.copy(uri = photo.uri) } })
            }
            JoinedChoice(
                options = listOf(FrontStyle.EdgeToEdge, FrontStyle.Framed),
                selected = draft.cover.style,
                label = { stringResource(if (it == FrontStyle.Framed) Res.string.print_framed else Res.string.print_edge_to_edge) },
                onSelect = { style -> actions.onChangeCover { it.copy(style = style) } },
            )
        }
    }
}

private val SourcePictureSize = 52.dp
private val ThumbMinWidth = 92.dp
private const val FIRST_SHOWN = 15
private const val MORE_SHOWN = 30
