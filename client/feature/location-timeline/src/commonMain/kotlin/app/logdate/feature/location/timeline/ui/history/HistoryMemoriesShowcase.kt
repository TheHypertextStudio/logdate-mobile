@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.location.timeline.ui.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.client.text.asString
import app.logdate.ui.audio.MomentAudioCard
import app.logdate.ui.common.buttonRole
import app.logdate.ui.common.clickableButton
import app.logdate.ui.handwriting.HandwritingPreview
import app.logdate.ui.media.grid.PhotoGridDefaults
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import app.logdate.ui.timeline.newstuff.TimelineMemoryTextBlock
import kotlin.uuid.Uuid

/**
 * The memories of a visit or a place: photos and videos in rows, then notes, recordings and
 * handwriting on the Timeline's own surfaces.
 */
@Composable
internal fun HistoryMemoriesShowcase(
    memories: List<HistoryMemoryUi>,
    onOpenMemory: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = true,
) {
    if (memories.isEmpty()) return
    val (visualMemories, nonVisualMemories) = remember(memories) { memories.partition { it.isPicture } }
    var photoRows by rememberSaveable { mutableIntStateOf(FIRST_ROWS) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
        Presence(value = visualMemories.takeIf { it.isNotEmpty() }) { visuals ->
            HistoryPhotoRows(
                pictures = visuals,
                photoHeight = if (emphasized) PhotoGridDefaults.Photos else PhotoGridDefaults.SmallPhotos,
                maxRows = photoRows,
                onOpenMemory = onOpenMemory,
                onShowMore = { photoRows += MORE_ROWS },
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

/** How many rows of photos show before the rest are asked for. */
private const val FIRST_ROWS = 3

/** How many more rows show each time. A place can hold hundreds of photos, too many to draw at once. */
private const val MORE_ROWS = 12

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
