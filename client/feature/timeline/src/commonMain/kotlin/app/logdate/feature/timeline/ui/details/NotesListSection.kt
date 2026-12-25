@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:no-wildcard-imports")

package app.logdate.feature.timeline.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.common.AspectRatios
import app.logdate.ui.common.ContextMenuArea
import app.logdate.ui.common.ContextMenuItem
import app.logdate.ui.common.EditorWindows
import app.logdate.ui.common.LocalEditorWindows
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.formatting.dateAndClockTime
import app.logdate.ui.common.headingText
import app.logdate.ui.common.noteDragSource
import app.logdate.ui.common.transitions.TransitionKeys
import app.logdate.ui.common.transitions.openedPageBounds
import app.logdate.ui.media.mediaDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.notes.NoteMediaKind
import app.logdate.ui.notes.ProportionalNoteMedia
import app.logdate.ui.provenance.CaptureTimeLabel
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.mediaPaper
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaPaper
import app.logdate.ui.theme.onMediaScrim
import app.logdate.ui.timeline.AudioNoteUiState
import app.logdate.ui.timeline.ImageNoteUiState
import app.logdate.ui.timeline.JournalBadgeRow
import app.logdate.ui.timeline.NoteUiState
import app.logdate.ui.timeline.TextNoteUiState
import app.logdate.ui.timeline.VideoNoteUiState
import logdate.client.feature.timeline.generated.resources.*
import logdate.client.feature.timeline.generated.resources.Res
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

@Composable
internal fun NotesListSection(
    notes: List<NoteUiState>,
    onJournalClick: (Uuid) -> Unit = {},
    onNoteClick: (Uuid) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(stringResource(Res.string.notes), style = MaterialTheme.typography.titleSmall, modifier = Modifier.headingText())
        val windows = LocalEditorWindows.current
        val openInNewWindow = stringResource(Res.string.open_in_new_window)
        notes.forEach { note ->
            ContextMenuArea(items = noteContextMenuItems(note.noteId, windows, openInNewWindow)) {
                Column(
                    modifier =
                        Modifier
                            .openedPageBounds(TransitionKeys.noteViewerTransition(note.noteId), remeasureToBounds = true)
                            .clickableButton { onNoteClick(note.noteId) },
                ) {
                    ContentSwap(targetState = note, contentKey = { it::class }, label = "DayNote") { shown ->
                        when (shown) {
                            is app.logdate.ui.timeline.HandwritingNoteUiState -> {
                                app.logdate.ui.handwriting.HandwritingPreview(
                                    shown.document,
                                    Modifier.fillMaxWidth().height(240.dp),
                                    unreadable = shown.unreadable,
                                )
                            }

                            is TextNoteUiState -> {
                                TextNoteSnippet(shown)
                            }

                            is ImageNoteUiState -> {
                                ImageNoteSnippet(shown)
                            }

                            is AudioNoteUiState -> {
                                AudioNoteSnippet(
                                    uiState = shown,
                                )
                            }

                            is VideoNoteUiState -> {
                                VideoNoteSnippet(shown)
                            }
                        }
                    }
                    JournalBadgeRow(journals = note.journals, onJournalClick = onJournalClick)
                }
            }
        }
    }
}

/**
 * Right-click and long-press actions for an entry in a day: "Open in new window" where LogDate can
 * open another window ([windows] is not null), and nothing otherwise.
 */
internal fun noteContextMenuItems(
    noteId: Uuid,
    windows: EditorWindows?,
    openInNewWindowLabel: String,
): List<ContextMenuItem> {
    if (windows == null) return emptyList()
    return listOf(ContextMenuItem(openInNewWindowLabel) { windows.openEntry(noteId.toString()) })
}

@Composable
private fun TextNoteSnippet(uiState: TextNoteUiState) {
    Column(
        modifier = Modifier.padding(vertical = Spacing.xs),
    ) {
        CaptureTimeLabel(
            text = uiState.timestamp.dateAndClockTime(),
            capturedOnWatch = uiState.capturedOnWatch,
            capturedDuring = uiState.capturedDuring,
        )

        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().noteDragSource(uiState.noteId.toString()),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.padding(Spacing.md),
            ) {
                Text(
                    text = uiState.text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ImageNoteSnippet(uiState: ImageNoteUiState) {
    Column(
        modifier = Modifier.padding(vertical = Spacing.xs),
    ) {
        CaptureTimeLabel(
            text = uiState.timestamp.dateAndClockTime(),
            capturedOnWatch = uiState.capturedOnWatch,
            capturedDuring = uiState.capturedDuring,
        )

        PresentedNoteMedia(
            noteId = uiState.noteId.toString(),
            presentation = uiState.presentation,
            caption = uiState.caption,
        ) { framed ->
            ProportionalNoteMedia(
                mediaRef = uiState.uri,
                kind = NoteMediaKind.Photo,
                maxHeight = TimelineMediaMaxHeight,
                contentDescription = mediaDescription(isVideo = false, altText = uiState.altText, capturedAt = uiState.timestamp),
                contentScale = if (framed) ContentScale.Fit else ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun VideoNoteSnippet(uiState: VideoNoteUiState) {
    Column(
        modifier = Modifier.padding(vertical = Spacing.xs),
    ) {
        CaptureTimeLabel(
            text = uiState.timestamp.dateAndClockTime(),
            capturedOnWatch = uiState.capturedOnWatch,
            capturedDuring = uiState.capturedDuring,
        )

        PresentedNoteMedia(
            noteId = uiState.noteId.toString(),
            presentation = uiState.presentation,
            caption = uiState.caption,
        ) {
            ProportionalNoteMedia(
                mediaRef = uiState.thumbnailUri ?: uiState.uri,
                kind = NoteMediaKind.Video,
                maxHeight = TimelineMediaMaxHeight,
                contentDescription = mediaDescription(isVideo = true, altText = uiState.altText, capturedAt = uiState.timestamp),
                initialRatio = AspectRatios.WIDESCREEN,
            )
        }
    }
}

/**
 * A photo or video in one of its two looks: framed, a print with the caption on the paper under the
 * picture, or edge to edge, with the caption over the bottom of the picture.
 */
@Composable
private fun PresentedNoteMedia(
    noteId: String,
    presentation: PhotoPresentation,
    caption: String,
    media: @Composable (framed: Boolean) -> Unit,
) {
    // A print keeps paper's small corners; edge-to-edge media takes the large shape.
    Surface(
        shape = if (presentation == PhotoPresentation.EdgeToEdge) MaterialTheme.shapes.large else MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().noteDragSource(noteId),
    ) {
        ContentSwap(targetState = presentation, label = "NoteMediaPresentation") { shown ->
            when (shown) {
                PhotoPresentation.Framed -> {
                    Column(Modifier.background(MaterialTheme.colorScheme.mediaPaper).padding(12.dp)) {
                        media(true)
                        Presence(value = caption.takeIf { it.isNotBlank() }) { text ->
                            Text(
                                text,
                                color = MaterialTheme.colorScheme.onMediaPaper,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
                            )
                        }
                    }
                }

                PhotoPresentation.EdgeToEdge -> {
                    Box {
                        media(false)
                        CaptionOverlay(caption)
                    }
                }
            }
        }
    }
}

/** A caption over the bottom of a photo or video, on a gradient so it stays legible. */
@Composable
private fun BoxScope.CaptionOverlay(caption: String) {
    Presence(
        value = caption.takeIf { it.isNotBlank() },
        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
        axis = PresenceAxis.None,
    ) { shownCaption ->
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, MaterialTheme.colorScheme.mediaScrim),
                        ),
                    ).padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = shownCaption,
                color = MaterialTheme.colorScheme.onMediaScrim,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Tall enough for a phone-width portrait at 3:4, so camera shots aren't squared off. */
private val TimelineMediaMaxHeight = 480.dp
