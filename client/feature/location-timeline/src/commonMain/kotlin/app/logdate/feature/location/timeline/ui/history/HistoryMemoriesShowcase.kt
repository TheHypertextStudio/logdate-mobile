@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.location.timeline.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.client.text.asString
import app.logdate.ui.audio.MomentAudioCard
import app.logdate.ui.handwriting.HandwritingPreview
import app.logdate.ui.theme.Spacing
import app.logdate.ui.timeline.MomentMediaUiState
import app.logdate.ui.timeline.newstuff.MomentMediaCollage
import app.logdate.ui.timeline.newstuff.TimelineMemoryTextBlock
import kotlin.uuid.Uuid

/**
 * Renders the visual media collage and individual note, audio, and handwriting memories
 * using LogDate's shared Timeline memory surfaces.
 */
@Composable
internal fun HistoryMemoriesShowcase(
    memories: List<HistoryMemoryUi>,
    onOpenMemory: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = true,
) {
    if (memories.isEmpty()) return
    val visualMemories =
        memories.filter {
            (it.kind == HistoryMemoryKind.Image || it.kind == HistoryMemoryKind.Video) &&
                it.thumbnailUri != null
        }
    val nonVisualMemories = memories.filterNot { it in visualMemories }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        if (visualMemories.isNotEmpty()) {
            MomentMediaCollage(
                media =
                    visualMemories.map { memory ->
                        MomentMediaUiState(
                            uri = memory.thumbnailUri.orEmpty(),
                            isVideo = memory.kind == HistoryMemoryKind.Video,
                            noteId = memory.id,
                        )
                    },
                emphasized = emphasized,
                showOverflowBadge = true,
                onOpenNote = onOpenMemory,
            )
        }

        nonVisualMemories.forEach { memory ->
            HistoryMemoryCard(
                memory = memory,
                emphasized = emphasized && visualMemories.isEmpty(),
                onOpenMemory = onOpenMemory,
            )
        }
    }
}

@Composable
internal fun HistoryMemoryCard(
    memory: HistoryMemoryUi,
    emphasized: Boolean,
    onOpenMemory: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (memory.kind == HistoryMemoryKind.Audio && memory.audio != null) {
        MomentAudioCard(
            audio = memory.audio,
            timeOfDay = null,
            modifier = modifier.fillMaxWidth().clickable { onOpenMemory(memory.id) },
        )
        return
    }
    if (memory.handwriting != null && !memory.handwritingUnreadable) {
        Surface(
            onClick = { onOpenMemory(memory.id) },
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            HandwritingPreview(
                document = memory.handwriting,
                modifier = Modifier.fillMaxWidth().height(140.dp).padding(Spacing.sm),
            )
        }
        return
    }
    TimelineMemoryTextBlock(
        text = memory.title.asString(),
        modifier = modifier,
        emphasized = emphasized,
        maxLines = 5,
        onClick = { onOpenMemory(memory.id) },
    )
}
