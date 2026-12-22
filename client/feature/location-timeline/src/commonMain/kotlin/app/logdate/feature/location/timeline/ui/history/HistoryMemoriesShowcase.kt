@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.location.timeline.ui.history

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
import app.logdate.ui.common.buttonRole
import app.logdate.ui.common.clickableButton
import app.logdate.ui.handwriting.HandwritingPreview
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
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

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
        Presence(value = visualMemories.takeIf { it.isNotEmpty() }) { visuals ->
            MomentMediaCollage(
                media =
                    visuals.map { memory ->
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
    ContentSwap(targetState = memory, contentKey = { it.presentation() }, label = "HistoryMemoryCard") { shown ->
        val audio = shown.audio
        val handwriting = shown.handwriting
        when {
            shown.kind == HistoryMemoryKind.Audio && audio != null -> {
                MomentAudioCard(
                    audio = audio,
                    timeOfDay = null,
                    modifier = modifier.fillMaxWidth().clickableButton { onOpenMemory(shown.id) },
                )
            }

            handwriting != null && !shown.handwritingUnreadable -> {
                Surface(
                    onClick = { onOpenMemory(shown.id) },
                    modifier = modifier.fillMaxWidth().buttonRole(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    HandwritingPreview(
                        document = handwriting,
                        modifier = Modifier.fillMaxWidth().height(140.dp).padding(Spacing.sm),
                    )
                }
            }

            else -> {
                TimelineMemoryTextBlock(
                    text = shown.title.asString(),
                    modifier = modifier,
                    emphasized = emphasized,
                    maxLines = 5,
                    onClick = { onOpenMemory(shown.id) },
                )
            }
        }
    }
}

/** Which card a memory renders as, so a memory's data can update without swapping its card. */
internal fun HistoryMemoryUi.presentation(): HistoryMemoryPresentation =
    when {
        kind == HistoryMemoryKind.Audio && audio != null -> HistoryMemoryPresentation.Audio
        handwriting != null && !handwritingUnreadable -> HistoryMemoryPresentation.Handwriting
        else -> HistoryMemoryPresentation.Text
    }

internal enum class HistoryMemoryPresentation { Audio, Handwriting, Text }
