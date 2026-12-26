@file:OptIn(ExperimentalLayoutApi::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.timeline.newstuff

import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.moments.MarkedMoment
import app.logdate.client.text.FACT_GAP
import app.logdate.ui.LocalSharedTransitionScope
import app.logdate.ui.audio.MomentAudioCard
import app.logdate.ui.common.transitions.TransitionKeys
import app.logdate.ui.common.transitions.openedPageBounds
import app.logdate.ui.handwriting.HandwritingPreview
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.profiles.PersonUiState
import app.logdate.ui.theme.Spacing
import app.logdate.ui.timeline.DayPresentation
import app.logdate.ui.timeline.ImageNoteUiState
import app.logdate.ui.timeline.MomentMediaUiState
import app.logdate.ui.timeline.MomentUiState
import app.logdate.ui.timeline.TimelineDayUiState
import app.logdate.ui.timeline.VideoNoteUiState
import coil3.compose.AsyncImage
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.timeline_moment_photo_count
import logdate.client.ui.generated.resources.timeline_open_full_entry
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

@Composable
internal fun SemanticTimelineDayContent(
    item: TimelineDayUiState,
    style: TimelineDayStyle,
    layoutMode: TimelineDayLayoutMode,
    modifier: Modifier = Modifier,
    pendingMomentContent: @Composable (MarkedMoment) -> Unit,
    onOpenTextNote: (Uuid) -> Unit = {},
) {
    val isCompact = layoutMode == TimelineDayLayoutMode.COMPACT
    val gap =
        when (layoutMode) {
            TimelineDayLayoutMode.COMPACT -> Spacing.lg
            TimelineDayLayoutMode.MEDIUM -> Spacing.lg
            TimelineDayLayoutMode.EXPANDED -> Spacing.xl
        }
    val momentMinWidth =
        when (layoutMode) {
            TimelineDayLayoutMode.COMPACT -> 0.dp
            TimelineDayLayoutMode.MEDIUM -> 260.dp
            TimelineDayLayoutMode.EXPANDED -> 300.dp
        }

    LookaheadScope {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = modifier.fillMaxWidth(),
        ) {
            item.moments.forEach { original ->
                val moment =
                    original.copy(
                        media =
                            original.media.map { media ->
                                media.copy(
                                    noteId =
                                        media.noteId ?: item.notes
                                            .firstOrNull { note ->
                                                when (note) {
                                                    is ImageNoteUiState -> note.uri == media.uri
                                                    is VideoNoteUiState -> note.uri == media.uri || note.thumbnailUri == media.uri
                                                    else -> false
                                                }
                                            }?.noteId,
                                )
                            },
                    )
                key(moment.id) {
                    val itemBounds =
                        if (moment.isHero || isCompact) {
                            Modifier
                                .fillMaxWidth()
                                .animateBounds(this@LookaheadScope)
                        } else {
                            Modifier
                                .widthIn(min = momentMinWidth)
                                .weight(1f, fill = true)
                                .animateBounds(this@LookaheadScope)
                        }

                    // The bounds stay on the swap, a direct child of the row; the click target stays on the content.
                    val itemModifier =
                        Modifier.fillMaxWidth().openTextEntryOnClick(
                            moment.entryNoteId()?.let { id -> { onOpenTextNote(id) } },
                        )
                    ContentSwap(
                        targetState = moment to item.dayPresentation,
                        modifier = itemBounds,
                        contentKey = { (target, presentation) -> target.slot(presentation) },
                        label = "TimelineMoment",
                    ) { (shown, presentation) ->
                        // While a moment changes slot, its outgoing and incoming layouts share note ids.
                        val sharedTransition =
                            LocalSharedTransitionScope.current.takeIf {
                                shown.slot(presentation) == moment.slot(item.dayPresentation)
                            }
                        val pending = shown.pendingMark
                        if (pending != null) {
                            Box(itemModifier) { pendingMomentContent(pending) }
                        } else if (presentation == DayPresentation.STACKED) {
                            CompositionLocalProvider(LocalSharedTransitionScope provides sharedTransition) {
                                StackedMomentCard(
                                    moment = shown,
                                    style = style,
                                    layoutMode = layoutMode,
                                    modifier = itemModifier,
                                    onOpenTextNote = onOpenTextNote,
                                )
                            }
                        } else if (shown.isHero) {
                            CompositionLocalProvider(LocalSharedTransitionScope provides sharedTransition) {
                                HeroMomentContainer(
                                    moment = shown,
                                    style = style,
                                    layoutMode = layoutMode,
                                    modifier = itemModifier,
                                    onOpenTextNote = onOpenTextNote,
                                )
                            }
                        } else {
                            CompositionLocalProvider(LocalSharedTransitionScope provides sharedTransition) {
                                SupportingMomentContainer(
                                    moment = shown,
                                    style = style,
                                    layoutMode = layoutMode,
                                    modifier = itemModifier,
                                    onOpenTextNote = onOpenTextNote,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Which container a moment renders in; a change swaps the container, while data updates keep it in place. */
private enum class MomentSlot { Pending, Stacked, Hero, Supporting }

private fun MomentUiState.slot(presentation: DayPresentation): MomentSlot =
    when {
        pendingMark != null -> MomentSlot.Pending
        presentation == DayPresentation.STACKED -> MomentSlot.Stacked
        isHero -> MomentSlot.Hero
        else -> MomentSlot.Supporting
    }

@Composable
private fun HeroMomentContainer(
    moment: MomentUiState,
    style: TimelineDayStyle,
    layoutMode: TimelineDayLayoutMode,
    modifier: Modifier = Modifier,
    onOpenTextNote: (Uuid) -> Unit,
) {
    Column(
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
        modifier = modifier.fillMaxWidth().animateContentSize(),
    ) {
        MomentHeader(moment = moment, timeOfDay = null, color = style.accentColor)

        Presence(value = moment.media.takeIf { it.isNotEmpty() }) { media ->
            Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))) {
                MomentMediaGrid(media = media, layoutMode = layoutMode, emphasized = true, onOpenNote = onOpenTextNote)
                Presence(
                    value = moment.places.firstOrNull(),
                    modifier = Modifier.align(Alignment.BottomCenter),
                    axis = PresenceAxis.None,
                ) { place ->
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    ) {
                        Text(
                            text =
                                place.title +
                                    if (media.size > 1) {
                                        FACT_GAP + stringResource(Res.string.timeline_moment_photo_count, media.size)
                                    } else {
                                        ""
                                    },
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                        )
                    }
                }
            }
        }

        Presence(value = moment.textSnippet) { snippet ->
            ContentSwap(targetState = moment.media.isEmpty(), label = "HeroMomentText") { withoutMedia ->
                if (withoutMedia) {
                    TimelineMemoryTextBlock(
                        text = snippet,
                        emphasized = true,
                        maxLines = 5,
                        containerColor = style.softAccentColor,
                        modifier = Modifier.noteViewerBounds(moment.textNoteId),
                        onClick = moment.openTextEntryAction(onOpenTextNote),
                    )
                } else {
                    TextQuoteContainer(
                        text = snippet,
                        modifier = Modifier.noteViewerBounds(moment.textNoteId),
                        onClick = moment.openTextEntryAction(onOpenTextNote),
                    )
                }
            }
        }

        Presence(value = moment.audio) { audio ->
            MomentAudioCard(
                audio = audio,
                timeOfDay = moment.timeOfDay,
                modifier =
                    Modifier
                        .noteViewerBounds(audio.noteId)
                        .openTextEntryOnClick(
                            audio.noteId?.let { id ->
                                {
                                    onOpenTextNote(id)
                                }
                            },
                        ),
            )
        }
        MomentHandwritingContent(moment, onOpenTextNote)
        PersonAvatarRow(people = moment.people)
    }
}

@Composable
private fun SupportingMomentContainer(
    moment: MomentUiState,
    style: TimelineDayStyle,
    layoutMode: TimelineDayLayoutMode,
    modifier: Modifier = Modifier,
    onOpenTextNote: (Uuid) -> Unit,
) {
    val imageWeight =
        when (layoutMode) {
            TimelineDayLayoutMode.COMPACT -> 0.4f
            TimelineDayLayoutMode.MEDIUM -> 0.35f
            TimelineDayLayoutMode.EXPANDED -> 0.3f
        }

    // A single photo beside its text reads as one inline row; anything else stacks. Changing between them
    // swaps the whole layout, while data updates keep it in place.
    ContentSwap(
        targetState = moment,
        contentKey = { it.media.size == 1 && it.textSnippet != null },
        label = "SupportingMoment",
    ) { shown ->
        val isSingleInline = shown.media.size == 1 && shown.textSnippet != null
        val targetIsSingleInline = moment.media.size == 1 && moment.textSnippet != null
        val sharedTransition = LocalSharedTransitionScope.current.takeIf { isSingleInline == targetIsSingleInline }
        val snippet = shown.textSnippet
        if (shown.media.size == 1 && snippet != null) {
            CompositionLocalProvider(LocalSharedTransitionScope provides sharedTransition) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = modifier.fillMaxWidth().animateContentSize(),
                ) {
                    MomentHeader(moment = shown, timeOfDay = shown.timeOfDay, color = style.accentColor)
                    MomentHandwritingContent(shown, onOpenTextNote)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        TimelineMediaTile(
                            media = shown.media.first().toMediaItem(),
                            onOpenNote = onOpenTextNote,
                            noteId = shown.media.first().noteId,
                            aspectRatio = 1f,
                            modifier = Modifier.weight(imageWeight),
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            modifier = Modifier.weight(1f - imageWeight),
                        ) {
                            TextQuoteContainer(
                                text = snippet,
                                maxLines = 5,
                                modifier = Modifier.noteViewerBounds(shown.textNoteId),
                                onClick = shown.openTextEntryAction(onOpenTextNote),
                            )
                            PersonAvatarRow(people = shown.people)
                        }
                    }
                }
            }
        } else {
            CompositionLocalProvider(LocalSharedTransitionScope provides sharedTransition) {
                Column(
                    verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
                    modifier = modifier.fillMaxWidth().animateContentSize(),
                ) {
                    MomentHeader(moment = shown, timeOfDay = shown.timeOfDay, color = style.accentColor)
                    MomentHandwritingContent(shown, onOpenTextNote)
                    Presence(value = shown.media.takeIf { it.isNotEmpty() }) { media ->
                        MomentMediaGrid(media = media, layoutMode = layoutMode, emphasized = false, onOpenNote = onOpenTextNote)
                    }
                    Presence(value = shown.audio) { audio ->
                        MomentAudioCard(
                            audio = audio,
                            timeOfDay = shown.timeOfDay,
                            modifier =
                                Modifier
                                    .noteViewerBounds(audio.noteId)
                                    .openTextEntryOnClick(
                                        audio.noteId?.let { id ->
                                            { onOpenTextNote(id) }
                                        },
                                    ),
                        )
                    }
                    Presence(value = shown.textSnippet) { text ->
                        TextQuoteContainer(
                            text = text,
                            maxLines = 6,
                            modifier = Modifier.noteViewerBounds(shown.textNoteId),
                            onClick = shown.openTextEntryAction(onOpenTextNote),
                        )
                    }
                    PersonAvatarRow(people = shown.people)
                }
            }
        }
    }
}

@Composable
private fun StackedMomentCard(
    moment: MomentUiState,
    style: TimelineDayStyle,
    layoutMode: TimelineDayLayoutMode,
    modifier: Modifier = Modifier,
    onOpenTextNote: (Uuid) -> Unit,
) {
    val cardPadding =
        when (layoutMode) {
            TimelineDayLayoutMode.COMPACT -> Spacing.md
            TimelineDayLayoutMode.MEDIUM -> Spacing.lg
            TimelineDayLayoutMode.EXPANDED -> Spacing.xl
        }
    Surface(
        color = if (moment.isHero) style.softAccentColor else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(if (moment.isHero) 28.dp else 20.dp),
        modifier = modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
            modifier = Modifier.padding(cardPadding),
        ) {
            MomentHeader(moment = moment, timeOfDay = moment.timeOfDay, color = style.accentColor)
            MomentHandwritingContent(moment, onOpenTextNote)
            Presence(value = moment.media.takeIf { it.isNotEmpty() }) { media ->
                MomentMediaGrid(media = media, layoutMode = layoutMode, emphasized = moment.isHero, onOpenNote = onOpenTextNote)
            }
            Presence(value = moment.audio) { audio ->
                MomentAudioCard(
                    audio = audio,
                    timeOfDay = moment.timeOfDay,
                    modifier =
                        Modifier
                            .noteViewerBounds(audio.noteId)
                            .openTextEntryOnClick(
                                audio.noteId?.let { id ->
                                    { onOpenTextNote(id) }
                                },
                            ),
                )
            }
            Presence(value = moment.textSnippet) { snippet ->
                Text(
                    text = snippet,
                    style = if (moment.isHero) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                    maxLines = if (layoutMode == TimelineDayLayoutMode.COMPACT) 4 else 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier
                            .noteViewerBounds(moment.textNoteId)
                            .openTextEntryOnClick(moment.openTextEntryAction(onOpenTextNote)),
                )
            }
            PersonAvatarRow(people = moment.people)
        }
    }
}

// region MD3 Expressive components

@Composable
private fun TextQuoteContainer(
    text: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 4,
    onClick: (() -> Unit)? = null,
) {
    TimelineMemoryTextBlock(text, modifier = modifier, maxLines = maxLines, onClick = onClick)
}

private fun MomentUiState.openTextEntryAction(onOpenTextNote: (Uuid) -> Unit): (() -> Unit)? =
    textNoteId?.let { id -> { onOpenTextNote(id) } }

@Composable
private fun Modifier.openTextEntryOnClick(onClick: (() -> Unit)?): Modifier =
    if (onClick == null) this else clickable(onClickLabel = stringResource(Res.string.timeline_open_full_entry), onClick = onClick)

@Composable
private fun PersonAvatarRow(
    people: List<PersonUiState>,
    modifier: Modifier = Modifier,
) {
    // Leaving with the last people on screen keeps the row from emptying before it collapses.
    Presence(value = people.takeIf { it.isNotEmpty() }, modifier = modifier) { shownPeople ->
        PersonAvatarChips(shownPeople)
    }
}

@Composable
private fun PersonAvatarChips(people: List<PersonUiState>) {
    Row(
        horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        people.take(4).forEach { person ->
            Row(
                horizontalArrangement = PresenceArrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ContentSwap(targetState = person.photoUri, label = "PersonAvatar") { photoUri ->
                    if (photoUri != null) {
                        AsyncImage(
                            model = photoUri,
                            contentDescription = person.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(24.dp).clip(CircleShape),
                        )
                    } else {
                        Box(
                            modifier =
                                Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = person.name.take(1).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }
                Text(
                    text = person.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Presence(value = (people.size - 4).takeIf { it > 0 }, axis = PresenceAxis.Horizontal) { overflow ->
            Text(
                text = "+$overflow",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun MomentMediaCollage(
    media: List<MomentMediaUiState>,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    showOverflowBadge: Boolean = true,
    onOpenNote: (Uuid) -> Unit = {},
) {
    MomentMediaGrid(
        media = media,
        layoutMode = TimelineDayLayoutMode.COMPACT,
        emphasized = emphasized,
        showOverflowBadge = showOverflowBadge,
        modifier = modifier,
        onOpenNote = onOpenNote,
    )
}

@Composable
internal fun MomentMediaGrid(
    media: List<MomentMediaUiState>,
    layoutMode: TimelineDayLayoutMode,
    emphasized: Boolean,
    modifier: Modifier = Modifier,
    showOverflowBadge: Boolean = false,
    onOpenNote: (Uuid) -> Unit = {},
) {
    // Up to three tiles show; more photos only add the overflow badge, so they keep the same arrangement.
    ContentSwap(
        targetState = media,
        modifier = modifier,
        contentKey = { it.size.coerceAtMost(3) },
        label = "MomentMediaGrid",
    ) { shown ->
        val sharedTransition = LocalSharedTransitionScope.current.takeIf { shown.size.coerceAtMost(3) == media.size.coerceAtMost(3) }
        when (shown.size) {
            0 -> {}

            1 -> {
                CompositionLocalProvider(LocalSharedTransitionScope provides sharedTransition) {
                    TimelineMediaTile(
                        media = shown.first().toMediaItem(),
                        onOpenNote = onOpenNote,
                        noteId = shown.first().noteId,
                        // A lone photo derives its height from its own width, so a portrait ratio that
                        // reads well on a phone grows taller than the viewport once the column widens.
                        // Widen the ratio as the column does to keep the whole photo on screen.
                        aspectRatio =
                            when {
                                layoutMode == TimelineDayLayoutMode.COMPACT && emphasized -> 1.2f
                                layoutMode == TimelineDayLayoutMode.COMPACT -> 1.05f
                                emphasized -> 1.5f
                                else -> 1.35f
                            },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            2 -> {
                CompositionLocalProvider(LocalSharedTransitionScope provides sharedTransition) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        TimelineMediaTile(
                            media = shown[0].toMediaItem(),
                            onOpenNote = onOpenNote,
                            noteId = shown[0].noteId,
                            aspectRatio = if (emphasized) 0.95f else 1f,
                            modifier = Modifier.weight(1.2f),
                        )
                        TimelineMediaTile(
                            media = shown[1].toMediaItem(),
                            onOpenNote = onOpenNote,
                            noteId = shown[1].noteId,
                            aspectRatio = if (layoutMode == TimelineDayLayoutMode.COMPACT) 0.95f else 1.15f,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            else -> {
                CompositionLocalProvider(LocalSharedTransitionScope provides sharedTransition) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        TimelineMediaTile(
                            media = shown.first().toMediaItem(),
                            onOpenNote = onOpenNote,
                            noteId = shown.first().noteId,
                            aspectRatio = if (emphasized) 0.9f else 1.05f,
                            modifier = Modifier.weight(1.35f),
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                            modifier = Modifier.weight(1f),
                        ) {
                            val tail = shown.drop(1).take(2)
                            val hiddenCount = (shown.size - 3).coerceAtLeast(0)
                            tail.forEachIndexed { index, item ->
                                Box(Modifier.fillMaxWidth()) {
                                    TimelineMediaTile(
                                        media = item.toMediaItem(),
                                        onOpenNote = onOpenNote,
                                        noteId = item.noteId,
                                        aspectRatio = 1.2f,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Presence(
                                        value = hiddenCount.takeIf { showOverflowBadge && it > 0 && index == tail.lastIndex },
                                        modifier = Modifier.align(Alignment.BottomEnd),
                                        axis = PresenceAxis.None,
                                    ) { count ->
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.65f),
                                            contentColor = Color.White,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.padding(Spacing.sm),
                                        ) {
                                            Text(
                                                text = "+$count",
                                                style = MaterialTheme.typography.labelLarge,
                                                modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// endregion

private fun MomentUiState.entryNoteId(): Uuid? =
    textNoteId ?: media.firstNotNullOfOrNull { it.noteId } ?: audio?.noteId ?: handwriting.firstOrNull()?.noteId

@Composable
private fun Modifier.noteViewerBounds(noteId: Uuid?): Modifier =
    if (noteId == null) {
        this
    } else {
        openedPageBounds(TransitionKeys.noteViewerTransition(noteId), remeasureToBounds = true)
    }

@Composable
private fun MomentHandwritingContent(
    moment: MomentUiState,
    onOpenNote: (Uuid) -> Unit,
) {
    moment.handwriting.forEach { note ->
        key(note.noteId) {
            HandwritingPreview(
                document = note.document,
                unreadable = note.unreadable,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .noteViewerBounds(note.noteId)
                        .openTextEntryOnClick { onOpenNote(note.noteId) },
            )
        }
    }
}
