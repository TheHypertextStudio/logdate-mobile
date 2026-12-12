package app.logdate.feature.journals.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.notes.NoteMediaImage
import app.logdate.ui.notes.NoteMediaKind
import app.logdate.ui.notes.ProportionalNoteMedia
import app.logdate.ui.theme.mediaPaper
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaPaper
import app.logdate.ui.theme.onMediaScrim

@Suppress("ktlint:standard:function-naming")
@Composable
internal fun JournalPhotoContent(entry: EntryDisplayData.ImageEntry) {
    JournalPresentedMedia(
        mediaRef = entry.mediaRef,
        kind = NoteMediaKind.Photo,
        caption = entry.caption,
        contentDescription = entry.caption,
        presentation = entry.presentation,
        edgeToEdgeRatio = 4f / 3f,
    )
}

/**
 * A photo or video in one of its two looks: framed, a print with the caption on the paper under the
 * picture, or edge to edge, with the caption over the bottom of the picture.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun JournalPresentedMedia(
    mediaRef: String,
    kind: NoteMediaKind,
    caption: String,
    contentDescription: String,
    presentation: PhotoPresentation,
    edgeToEdgeRatio: Float,
) {
    ContentSwap(targetState = presentation) { shown ->
        when (shown) {
            PhotoPresentation.Framed -> {
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.mediaPaper).padding(12.dp)) {
                    ProportionalNoteMedia(
                        mediaRef = mediaRef,
                        kind = kind,
                        contentDescription = contentDescription,
                        maxHeight = 420.dp,
                        contentScale = ContentScale.Fit,
                    )
                    Presence(visible = caption.isNotBlank()) {
                        Text(
                            caption,
                            color = MaterialTheme.colorScheme.onMediaPaper,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
                        )
                    }
                }
            }

            PhotoPresentation.EdgeToEdge -> {
                Box(Modifier.fillMaxWidth().aspectRatio(edgeToEdgeRatio).clip(MaterialTheme.shapes.large)) {
                    NoteMediaImage(
                        mediaRef = mediaRef,
                        kind = kind,
                        contentDescription = contentDescription,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Presence(
                        visible = caption.isNotBlank(),
                        modifier = Modifier.align(Alignment.BottomStart),
                        axis = PresenceAxis.None,
                    ) {
                        Text(
                            caption,
                            color = MaterialTheme.colorScheme.onMediaScrim,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush
                                            .verticalGradient(
                                                listOf(Color.Transparent, MaterialTheme.colorScheme.mediaScrim),
                                            ),
                                    ).padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}
